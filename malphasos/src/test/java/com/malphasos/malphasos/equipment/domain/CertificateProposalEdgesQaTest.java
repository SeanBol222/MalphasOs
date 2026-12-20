package com.malphasos.malphasos.equipment.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction.Confidence;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction.Field;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction.Point;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateProposal;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateProposalRule;
import com.malphasos.malphasos.equipment.domain.referenceStandard.UnitOption;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Los bordes de la regla de la propuesta que la segunda ronda completa encontró sin prueba (QA, 2026-12-20): cada caso
 * mata una mutación que la batería dejaba pasar. Los certificados, los números y las unidades son inventados.
 */
class CertificateProposalEdgesQaTest {

    private static final UUID MASA = UUID.fromString("00000000-0000-0000-0000-0000000a55a0");
    private static final UUID TEMPERATURA = UUID.fromString("00000000-0000-0000-0000-0000000de400");
    private static final UUID HUMEDAD = UUID.fromString("00000000-0000-0000-0000-00000000c0d0");
    private static final UnitOption G = unidad("g", "Masa", MASA, "1");
    private static final UnitOption KG = unidad("kg", "Masa", MASA, "1000");
    private static final UnitOption CELSIUS = unidad("°C", "Temperatura", TEMPERATURA, null);
    private static final UnitOption KELVIN = unidad("K", "Temperatura", TEMPERATURA, "1");
    private static final UnitOption PORCIENTO = unidad("%", "Humedad relativa", HUMEDAD, "1");
    private static final List<UnitOption> CATALOGO = List.of(G, KG, CELSIUS, KELVIN, PORCIENTO);
    private static final LocalDate HOY = LocalDate.of(2026, 12, 19);

    private static UnitOption unidad(String simbolo, String magnitud, UUID idMagnitud, String factor) {
        return UnitOption.of(UUID.nameUUIDFromBytes(simbolo.getBytes()), simbolo, magnitud, idMagnitud,
                factor == null ? null : new BigDecimal(factor));
    }

    private static Point punto(String unidad, String escrita, String u, String k, Integer pagina) {
        return new Point(unidad, escrita, "punto " + pagina, u, k, false, pagina, Confidence.ALTA);
    }

    private static CertificateExtraction certificado(Field certificado, Field fecha, List<Point> puntos) {
        return new CertificateExtraction(true, new Field("PE-1", 1, Confidence.ALTA), certificado,
                Field.VACIO, fecha, Field.VACIO, Field.VACIO, puntos, 10, 10);
    }

    private static CertificateProposal proponer(CertificateExtraction leido, Set<UUID> enUso, int paginas) {
        return CertificateProposalRule.propose(leido, "PE-1", CATALOGO, enUso, paginas, HOY).orElseThrow();
    }

    private static List<CertificateProposal.Uncertainty> incertidumbres(Set<UUID> enUso, Point... puntos) {
        return proponer(certificado(new Field("LE-1", 1, Confidence.ALTA), Field.VACIO, List.of(puntos)), enUso, 3)
                .incertidumbres();
    }

    @Nested
    @DisplayName("Los textos y las fechas")
    class Textos {

        @Test
        @DisplayName("un certificado sin ningún texto pero con puntos sí se propone: lo que falta son los textos")
        void soloPuntos() {
            CertificateExtraction leido = new CertificateExtraction(true, Field.VACIO, Field.VACIO, Field.VACIO,
                    Field.VACIO, Field.VACIO, Field.VACIO, List.of(punto("g", "g", "0.3", "2", 1)), 10, 10);

            Optional<CertificateProposal> propuesta =
                    CertificateProposalRule.propose(leido, "PE-1", CATALOGO, Set.of(), 3, HOY);

            assertThat(propuesta).isPresent();
            assertThat(propuesta.get().incertidumbres()).singleElement()
                    .satisfies(u -> assertThat(u.incertidumbre()).isEqualByComparingTo("0.3"));
        }

        @Test
        @DisplayName("la última página del PDF se cree, la siguiente no")
        void paginaFueraDelPdf() {
            CertificateProposal ultima = proponer(certificado(new Field("LE-1", 3, Confidence.ALTA), Field.VACIO,
                    List.of()), Set.of(), 3);
            CertificateProposal pasada = proponer(certificado(new Field("LE-1", 4, Confidence.ALTA), Field.VACIO,
                    List.of()), Set.of(), 3);

            assertThat(ultima.certificado().pagina()).isEqualTo(3);
            assertThat(pasada.certificado().pagina()).isNull();
        }

        @Test
        @DisplayName("un dato que no vino pero que la IA marcó como dudoso sigue dudoso")
        void ausenteYDudoso() {
            CertificateProposal propuesta = proponer(certificado(new Field(null, 2, Confidence.BAJA), Field.VACIO,
                    List.of(punto("g", "g", "0.3", "2", 1))), Set.of(), 3);

            assertThat(propuesta.certificado().valor()).isNull();
            assertThat(propuesta.certificado().pagina()).isNull();
            assertThat(propuesta.certificado().dudoso()).isTrue();
        }

        @Test
        @DisplayName("el largo de la columna se cuenta en caracteres, no en unidades de UTF-16")
        void largoEnCaracteres() {
            String ochentaDobles = "𝟏".repeat(80);

            CertificateProposal propuesta = proponer(certificado(new Field(ochentaDobles, 1, Confidence.ALTA),
                    Field.VACIO, List.of()), Set.of(), 3);

            assertThat(ochentaDobles.length()).isEqualTo(160);
            assertThat(propuesta.certificado().valor()).isEqualTo(ochentaDobles);
            assertThat(propuesta.certificado().dudoso()).isFalse();
        }

        @Test
        @DisplayName("una fecha válida leída con confianza baja se propone, marcada para revisar")
        void fechaDudosa() {
            CertificateProposal propuesta = proponer(certificado(new Field("LE-1", 1, Confidence.ALTA),
                    new Field("2026-11-12", 1, Confidence.BAJA), List.of()), Set.of(), 3);

            assertThat(propuesta.fechaCalibracion().valor()).isEqualTo(LocalDate.of(2026, 11, 12));
            assertThat(propuesta.fechaCalibracion().dudoso()).isTrue();
        }

        @Test
        @DisplayName("una serie más larga que su columna no se propone, pero dice de qué página salió")
        void serieLarga() {
            CertificateExtraction leido = new CertificateExtraction(true, new Field("S".repeat(61), 2, Confidence.ALTA),
                    new Field("LE-1", 1, Confidence.ALTA), Field.VACIO, Field.VACIO, Field.VACIO, Field.VACIO,
                    List.of(), 10, 10);

            CertificateProposal propuesta =
                    CertificateProposalRule.propose(leido, "S".repeat(61), CATALOGO, Set.of(), 3, HOY).orElseThrow();

            assertThat(propuesta.serie().valor()).isNull();
            assertThat(propuesta.serie().pagina()).isEqualTo(2);
            assertThat(propuesta.serie().coincide()).isFalse();
        }

        @Test
        @DisplayName("una serie de exactamente 60 caracteres sí se propone")
        void serieDeSesenta() {
            String sesenta = "S".repeat(60);
            CertificateExtraction leido = new CertificateExtraction(true, new Field(sesenta, 1, Confidence.ALTA),
                    new Field("LE-1", 1, Confidence.ALTA), Field.VACIO, Field.VACIO, Field.VACIO, Field.VACIO,
                    List.of(), 10, 10);

            CertificateProposal propuesta =
                    CertificateProposalRule.propose(leido, sesenta, CATALOGO, Set.of(), 3, HOY).orElseThrow();

            assertThat(propuesta.serie().valor()).isEqualTo(sesenta);
            assertThat(propuesta.serie().coincide()).isTrue();
        }
    }

    @Nested
    @DisplayName("Las unidades")
    class Unidades {

        @Test
        @DisplayName("dos puntos de una unidad que no está en el catálogo, escrita con mayúsculas distintas, son un grupo")
        void unidadDesconocidaSinMayusculas() {
            List<CertificateProposal.Uncertainty> filas = incertidumbres(Set.of(),
                    punto("OTRA", "mmH2O", "0.4", "2", 1), punto("OTRA", "MMH2O", "0.5", "2", 2));

            assertThat(filas).singleElement().satisfies(u -> {
                assertThat(u.idUnidad()).isNull();
                assertThat(u.puntosLeidos()).isEqualTo(2);
                assertThat(u.incertidumbre()).isEqualByComparingTo("0.5");
            });
        }

        @Test
        @DisplayName("«OTRA» no es una unidad aunque el catálogo tenga una con ese símbolo")
        void otraNoEsUnaUnidad() {
            UnitOption otra = UnitOption.of(UUID.nameUUIDFromBytes("OTRA".getBytes()), "OTRA", null, null, null);
            CertificateExtraction leido = certificado(new Field("LE-1", 1, Confidence.ALTA), Field.VACIO,
                    List.of(punto("OTRA", "mmH2O", "0.4", "2", 1)));

            CertificateProposal propuesta =
                    CertificateProposalRule.propose(leido, "PE-1", List.of(otra, G), Set.of(), 3, HOY).orElseThrow();

            assertThat(propuesta.incertidumbres()).singleElement().satisfies(u -> {
                assertThat(u.idUnidad()).isNull();
                assertThat(u.dudoso()).isTrue();
            });
        }

        @Test
        @DisplayName("una unidad leída sin factor no se convierte aunque el patrón se use en otra de su magnitud con factor")
        void sinFactorSeQuedaEnLaLeida() {
            List<CertificateProposal.Uncertainty> filas =
                    incertidumbres(Set.of(KELVIN.id()), punto("°C", "°C", "0.3", "2", 1));

            assertThat(filas).singleElement().satisfies(u -> {
                assertThat(u.idUnidad()).isEqualTo(CELSIUS.id());
                assertThat(u.incertidumbre()).isEqualByComparingTo("0.3");
                assertThat(u.nota()).isNull();
                assertThat(u.dudoso()).isFalse();
            });
        }

        @Test
        @DisplayName("sin la unidad escrita no hay nada que comparar: no se marca")
        void sinUnidadEscrita() {
            List<CertificateProposal.Uncertainty> filas = incertidumbres(Set.of(), punto("g", "  ", "0.3", "2", 1));

            assertThat(filas).singleElement().satisfies(u -> {
                assertThat(u.dudoso()).isFalse();
                assertThat(u.nota()).isNull();
            });
        }

        @Test
        @DisplayName("«%RH» escrito es el «%» de la humedad relativa")
        void porcientoRh() {
            List<CertificateProposal.Uncertainty> filas = incertidumbres(Set.of(), punto("%", "%RH", "1.5", "2", 1));

            assertThat(filas).singleElement().satisfies(u -> {
                assertThat(u.dudoso()).isFalse();
                assertThat(u.nota()).isNull();
            });
        }

        @Test
        @DisplayName("convertir g a kg con más de seis decimales redondea hacia arriba, no a la mitad")
        void haciaArriba() {
            List<CertificateProposal.Uncertainty> filas =
                    incertidumbres(Set.of(KG.id()), punto("g", "g", "0.123451", "2", 1));

            assertThat(filas).singleElement().satisfies(u -> {
                assertThat(u.idUnidad()).isEqualTo(KG.id());
                assertThat(u.incertidumbre()).isEqualByComparingTo("0.000124");
                assertThat(u.dudoso()).isTrue();
            });
        }
    }

    @Nested
    @DisplayName("Los puntos y los números")
    class Puntos {

        @Test
        @DisplayName("un grupo con un punto relativo y otro ilegible dice que no se pudo leer ningún número")
        void relativoEIlegible() {
            Point relativo = new Point("g", "g", "punto 1", "0.5", "2", true, 1, Confidence.ALTA);
            Point ilegible = punto("g", "g", "no sé", "2", 2);

            List<CertificateProposal.Uncertainty> filas = incertidumbres(Set.of(), relativo, ilegible);

            assertThat(filas).singleElement().satisfies(u -> {
                assertThat(u.incertidumbre()).isNull();
                assertThat(u.nota()).contains("No se pudo leer el número de ningún punto")
                        .doesNotContain("Viene como porcentaje de la lectura");
            });
        }

        @Test
        @DisplayName("sin ningún número, la fila dice la página del primer punto del grupo")
        void sinNumeroLaPaginaDelPrimero() {
            List<CertificateProposal.Uncertainty> filas = incertidumbres(Set.of(),
                    punto("g", "g", "no sé", "2", 1), punto("g", "g", "tampoco", "2", 2));

            assertThat(filas).singleElement().satisfies(u -> {
                assertThat(u.incertidumbre()).isNull();
                assertThat(u.pagina()).isEqualTo(1);
            });
        }

        @Test
        @DisplayName("un separador seguido de cuatro cifras no es de miles: no se avisa")
        void cuatroCifrasNoSonMiles() {
            List<CertificateProposal.Uncertainty> filas = incertidumbres(Set.of(), punto("g", "g", "1,2345", "2", 1));

            assertThat(filas).singleElement().satisfies(u -> {
                assertThat(u.incertidumbre()).isEqualByComparingTo("1.2345");
                assertThat(u.nota()).isNull();
                assertThat(u.dudoso()).isFalse();
            });
        }

        @Test
        @DisplayName("el texto del punto que pasa de 80 caracteres no se muestra")
        void puntoLargo() {
            Point largo = new Point("g", "g", "x".repeat(81), "0.3", "2", false, 1, Confidence.ALTA);
            Point justo = new Point("g", "g", "y".repeat(80), "0.2", "2", false, 2, Confidence.ALTA);

            assertThat(incertidumbres(Set.of(), largo)).singleElement()
                    .satisfies(u -> assertThat(u.punto()).isNull());
            assertThat(incertidumbres(Set.of(), justo)).singleElement()
                    .satisfies(u -> assertThat(u.punto()).isEqualTo("y".repeat(80)));
        }

        @Test
        @DisplayName("k = 1 exacto se acepta")
        void kUno() {
            assertThat(incertidumbres(Set.of(), punto("g", "g", "0.3", "1", 1))).singleElement().satisfies(u -> {
                assertThat(u.factorCobertura()).isEqualByComparingTo("1");
                assertThat(u.dudoso()).isFalse();
            });
        }

        @Test
        @DisplayName("un número escrito con más de 40 caracteres no se lee, aunque sea un número")
        void numeroLargo() {
            String cuarentaYUno = "0".repeat(25) + ".3" + "0".repeat(14);
            String cuarenta = "0".repeat(24) + ".3" + "0".repeat(14);

            assertThat(cuarentaYUno).hasSize(41);
            assertThat(cuarenta).hasSize(40);
            assertThat(incertidumbres(Set.of(), punto("g", "g", cuarentaYUno, "2", 1))).singleElement()
                    .satisfies(u -> assertThat(u.incertidumbre()).isNull());
            assertThat(incertidumbres(Set.of(), punto("g", "g", cuarenta, "2", 1))).singleElement()
                    .satisfies(u -> assertThat(u.incertidumbre()).isEqualByComparingTo("0.3"));
        }

        @Test
        @DisplayName("un número con más de 18 decimales no se lee, aunque los de más sean ceros (SaneDecimal)")
        void escalaDeMas() {
            assertThat(incertidumbres(Set.of(), punto("g", "g", "0.3" + "0".repeat(18), "2", 1))).singleElement()
                    .satisfies(u -> assertThat(u.incertidumbre()).isNull());
            assertThat(incertidumbres(Set.of(), punto("g", "g", "0.3" + "0".repeat(17), "2", 1))).singleElement()
                    .satisfies(u -> assertThat(u.incertidumbre()).isEqualByComparingTo("0.3"));
        }
    }
}
