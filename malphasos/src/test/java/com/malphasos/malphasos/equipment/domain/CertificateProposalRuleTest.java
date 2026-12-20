package com.malphasos.malphasos.equipment.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction.Confidence;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction.Field;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction.Point;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateProposal;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateProposalRule;
import com.malphasos.malphasos.equipment.domain.referenceStandard.UnitOption;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** De lo que la IA leyó a lo que el servidor propone (V77, D4, D10, R5, R6): sin red, con datos inventados. */
class CertificateProposalRuleTest {

    private static final LocalDate HOY = LocalDate.of(2026, 12, 19);
    private static final UUID CELSIUS = UUID.randomUUID();
    private static final UUID HUMEDAD = UUID.randomUUID();
    private static final UUID CONCENTRACION = UUID.randomUUID();
    private static final List<UnitOption> UNIDADES = List.of(UnitOption.of(CELSIUS, "°C", "Temperatura", null, null),
            UnitOption.of(HUMEDAD, "%HR", "Humedad relativa", null, null));

    private static Field alta(String valor, int pagina) {
        return new Field(valor, pagina, Confidence.ALTA);
    }

    private static Field baja(String valor, int pagina) {
        return new Field(valor, pagina, Confidence.BAJA);
    }

    private static Point punto(String unidad, String u, String k, boolean relativa, Confidence confianza) {
        return new Point(unidad, unidad, "punto " + u, u, k, relativa, 2, confianza);
    }

    private static Point punto(String unidad, String u, String k) {
        return punto(unidad, u, k, false, Confidence.ALTA);
    }

    private static CertificateExtraction extraccion(Field serie, Field certificado, Field laboratorio, Field fecha,
                                                    Point... puntos) {
        return new CertificateExtraction(true, serie, certificado, laboratorio, fecha, alta("10 °C a 50 °C", 1),
                alta("0,1 °C", 1), Arrays.asList(puntos), 1200, 300);
    }

    private static CertificateExtraction conPuntos(Point... puntos) {
        return extraccion(alta("TH-0000", 1), alta("LE-2026-0412", 1), alta("Laboratorio de ejemplo", 1),
                alta("2026-11-12", 1), puntos);
    }

    private static CertificateProposal proponer(CertificateExtraction leido) {
        return CertificateProposalRule.propose(leido, "TH-0000", UNIDADES, Set.of(), 3, HOY).orElseThrow();
    }

    @Nested
    class NoEsUnCertificado {

        @Test
        @DisplayName("si la IA dice que no es un certificado de calibración, no hay propuesta")
        void noLoEs() {
            CertificateExtraction leido = new CertificateExtraction(false, alta("TH-0000", 1), alta("X", 1),
                    Field.VACIO, Field.VACIO, Field.VACIO, Field.VACIO, List.of(punto("°C", "0.3", "2")), 1, 1);

            assertThat(CertificateProposalRule.propose(leido, "TH-0000", UNIDADES, Set.of(), 3, HOY)).isEmpty();
        }

        @Test
        @DisplayName("si no se leyó ningún campo ni ningún punto, no hay propuesta")
        void nadaLeido() {
            CertificateExtraction leido = new CertificateExtraction(true, new Field("  ", 1, Confidence.ALTA),
                    Field.VACIO, Field.VACIO, Field.VACIO, Field.VACIO, null, List.of(), 1, 1);

            assertThat(CertificateProposalRule.propose(leido, "TH-0000", UNIDADES, Set.of(), 3, HOY)).isEmpty();
        }

        @Test
        @DisplayName("con un solo campo leído sí hay propuesta")
        void unCampo() {
            CertificateExtraction leido = new CertificateExtraction(true, Field.VACIO, alta("LE-1", 1),
                    Field.VACIO, Field.VACIO, Field.VACIO, Field.VACIO, List.of(), 1, 1);

            assertThat(CertificateProposalRule.propose(leido, "TH-0000", UNIDADES, Set.of(), 3, HOY)).isPresent();
        }
    }

    @Nested
    class LosTextos {

        @Test
        @DisplayName("lo leído con confianza alta va tal cual, con su página")
        void talCual() {
            CertificateProposal propuesta = proponer(conPuntos());

            assertThat(propuesta.certificado()).isEqualTo(new CertificateProposal.Read<>("LE-2026-0412", 1, false));
            assertThat(propuesta.empresaCalibradora().valor()).isEqualTo("Laboratorio de ejemplo");
            assertThat(propuesta.rango().valor()).isEqualTo("10 °C a 50 °C");
            assertThat(propuesta.resolucion().valor()).isEqualTo("0,1 °C");
        }

        @Test
        @DisplayName("lo leído con confianza baja va marcado para revisar")
        void dudoso() {
            CertificateProposal propuesta = proponer(extraccion(alta("TH-0000", 1), baja("LE-1", 1),
                    alta("Lab", 1), alta("2026-11-12", 1)));

            assertThat(propuesta.certificado()).isEqualTo(new CertificateProposal.Read<>("LE-1", 1, true));
        }

        @Test
        @DisplayName("un texto que no cabe en su columna queda nulo y dudoso: no se corta (R6)")
        void noCabe() {
            CertificateProposal propuesta = proponer(extraccion(alta("TH-0000", 1), alta("C".repeat(81), 1),
                    alta("L".repeat(121), 2), alta("2026-11-12", 1)));

            assertThat(propuesta.certificado()).isEqualTo(new CertificateProposal.Read<>(null, 1, true));
            assertThat(propuesta.empresaCalibradora()).isEqualTo(new CertificateProposal.Read<>(null, 2, true));
        }

        @Test
        @DisplayName("80 caracteres en el certificado sí caben")
        void justoCabe() {
            CertificateProposal propuesta = proponer(extraccion(alta("TH-0000", 1), alta("C".repeat(80), 1),
                    alta("Lab", 1), alta("2026-11-12", 1)));

            assertThat(propuesta.certificado().valor()).hasSize(80);
        }

        @Test
        @DisplayName("lo que no vino queda nulo y sin página, aunque la IA diga una")
        void loQueNoVino() {
            CertificateProposal propuesta = proponer(extraccion(alta("TH-0000", 1), new Field(null, 2, Confidence.ALTA),
                    alta("Lab", 1), alta("2026-11-12", 1)));

            assertThat(propuesta.certificado()).isEqualTo(new CertificateProposal.Read<>(null, null, false));
        }

        @Test
        @DisplayName("una página fuera del PDF no se cree")
        void paginaFuera() {
            CertificateProposal propuesta = proponer(extraccion(alta("TH-0000", 1), alta("LE-1", 9),
                    alta("Lab", 0), alta("2026-11-12", 1)));

            assertThat(propuesta.certificado().pagina()).isNull();
            assertThat(propuesta.empresaCalibradora().pagina()).isNull();
        }
    }

    @Nested
    class LaFecha {

        @Test
        @DisplayName("una fecha ISO pasada se propone")
        void valida() {
            assertThat(proponer(conPuntos()).fechaCalibracion())
                    .isEqualTo(new CertificateProposal.Read<>(LocalDate.of(2026, 11, 12), 1, false));
        }

        @Test
        @DisplayName("hoy todavía vale")
        void hoy() {
            CertificateProposal propuesta = proponer(extraccion(alta("TH-0000", 1), alta("LE-1", 1),
                    alta("Lab", 1), alta("2026-12-19", 1)));

            assertThat(propuesta.fechaCalibracion().valor()).isEqualTo(HOY);
        }

        @Test
        @DisplayName("una fecha posterior a hoy queda nula y dudosa")
        void futura() {
            CertificateProposal propuesta = proponer(extraccion(alta("TH-0000", 1), alta("LE-1", 1),
                    alta("Lab", 1), alta("2026-12-20", 1)));

            assertThat(propuesta.fechaCalibracion()).isEqualTo(new CertificateProposal.Read<>(null, 1, true));
        }

        @Test
        @DisplayName("lo que no es una fecha queda nulo y dudoso")
        void noEsFecha() {
            for (String rara : List.of("12/11/2026", "2026-02-30", "ayer")) {
                CertificateProposal propuesta = proponer(extraccion(alta("TH-0000", 1), alta("LE-1", 1),
                        alta("Lab", 1), alta(rara, 1)));

                assertThat(propuesta.fechaCalibracion()).as(rara)
                        .isEqualTo(new CertificateProposal.Read<>(null, 1, true));
            }
        }
    }

    @Nested
    class LaSerie {

        @Test
        @DisplayName("coincide sin espacios, sin guiones y sin mayúsculas")
        void coincide() {
            CertificateProposal propuesta = CertificateProposalRule.propose(extraccion(alta(" th 0000 ", 1),
                    alta("LE-1", 1), alta("Lab", 1), alta("2026-11-12", 1)), "TH-0000", UNIDADES, Set.of(), 3, HOY).orElseThrow();

            assertThat(propuesta.serie()).isEqualTo(new CertificateProposal.Serial("th 0000", 1, true));
        }

        @Test
        @DisplayName("otra serie no coincide")
        void otra() {
            assertThat(proponer(extraccion(alta("TH-0001", 1), alta("LE-1", 1), alta("Lab", 1),
                    alta("2026-11-12", 1))).serie().coincide()).isFalse();
        }

        @Test
        @DisplayName("sin serie leída no coincide")
        void sinSerie() {
            assertThat(proponer(extraccion(Field.VACIO, alta("LE-1", 1), alta("Lab", 1), alta("2026-11-12", 1)))
                    .serie()).isEqualTo(new CertificateProposal.Serial(null, null, false));
        }

        @Test
        @DisplayName("una serie hecha solo de guiones no coincide con nada")
        void soloGuiones() {
            assertThat(CertificateProposalRule.propose(extraccion(alta("--", 1), alta("LE-1", 1), alta("Lab", 1),
                    alta("2026-11-12", 1)), "-", UNIDADES, Set.of(), 3, HOY).orElseThrow().serie().coincide()).isFalse();
        }
    }

    @Nested
    class LasIncertidumbres {

        @Test
        @DisplayName("un solo punto: su U, su k y su página")
        void unPunto() {
            CertificateProposal.Uncertainty u = proponer(conPuntos(punto("°C", "0.30", "2"))).incertidumbres().getFirst();

            assertThat(u.idUnidad()).isEqualTo(CELSIUS);
            assertThat(u.unidadLeida()).isEqualTo("°C");
            assertThat(u.incertidumbre()).isEqualByComparingTo("0.30");
            assertThat(u.factorCobertura()).isEqualByComparingTo("2");
            assertThat(u.pagina()).isEqualTo(2);
            assertThat(u.punto()).isEqualTo("punto 0.30");
            assertThat(u.puntosLeidos()).isEqualTo(1);
            assertThat(u.dudoso()).isFalse();
            assertThat(u.nota()).isNull();
        }

        @Test
        @DisplayName("varios puntos de una unidad: la mayor, con el k y la página de ese punto (D4)")
        void laMayor() {
            Point chico = new Point("°C", "°C", "10 °C", "0.2", "2", false, 1, Confidence.ALTA);
            Point grande = new Point("°C", "°C", "40 °C", "0.35", "2", false, 3, Confidence.ALTA);
            Point medio = new Point("°C", "°C", "25 °C", "0.3", "2", false, 2, Confidence.ALTA);

            CertificateProposal.Uncertainty u = proponer(conPuntos(chico, grande, medio)).incertidumbres().getFirst();

            assertThat(u.incertidumbre()).isEqualByComparingTo("0.35");
            assertThat(u.punto()).isEqualTo("40 °C");
            assertThat(u.pagina()).isEqualTo(3);
            assertThat(u.puntosLeidos()).isEqualTo(3);
            assertThat(u.dudoso()).isFalse();
        }

        @Test
        @DisplayName("un empate se queda con el primero")
        void empate() {
            Point primero = new Point("°C", "°C", "10 °C", "0.3", "2", false, 1, Confidence.ALTA);
            Point segundo = new Point("°C", "°C", "40 °C", "0.30", "2", false, 2, Confidence.ALTA);

            assertThat(proponer(conPuntos(primero, segundo)).incertidumbres().getFirst().punto()).isEqualTo("10 °C");
        }

        @Test
        @DisplayName("cada unidad, su grupo, en el orden en que aparecen")
        void porUnidad() {
            List<CertificateProposal.Uncertainty> us = proponer(conPuntos(punto("%HR", "1.5", "2"),
                    punto("°C", "0.3", "2"), punto("%HR", "2.1", "2"))).incertidumbres();

            assertThat(us).extracting(CertificateProposal.Uncertainty::idUnidad).containsExactly(HUMEDAD, CELSIUS);
            assertThat(us.getFirst().incertidumbre()).isEqualByComparingTo("2.1");
            assertThat(us.getFirst().puntosLeidos()).isEqualTo(2);
        }

        @Test
        @DisplayName("todos relativos: sin U, dudoso y con la nota (R5)")
        void todosRelativos() {
            CertificateProposal.Uncertainty u = proponer(conPuntos(punto("°C", "0.5", "2", true, Confidence.ALTA),
                    punto("°C", "0.7", "2", true, Confidence.ALTA))).incertidumbres().getFirst();

            assertThat(u.incertidumbre()).isNull();
            assertThat(u.factorCobertura()).isNull();
            assertThat(u.dudoso()).isTrue();
            assertThat(u.nota()).isEqualTo("Viene como porcentaje de la lectura");
            assertThat(u.puntosLeidos()).isEqualTo(2);
        }

        @Test
        @DisplayName("relativos y absolutos: la mayor de los absolutos, dudosa")
        void mezclados() {
            CertificateProposal.Uncertainty u = proponer(conPuntos(punto("°C", "5", "2", true, Confidence.ALTA),
                    punto("°C", "0.3", "2"))).incertidumbres().getFirst();

            assertThat(u.incertidumbre()).isEqualByComparingTo("0.3");
            assertThat(u.dudoso()).isTrue();
            assertThat(u.nota()).isNotNull();
        }

        @Test
        @DisplayName("un punto con confianza baja hace dudoso a su grupo")
        void confianzaBaja() {
            assertThat(proponer(conPuntos(punto("°C", "0.3", "2"), punto("°C", "0.1", "2", false, Confidence.BAJA)))
                    .incertidumbres().getFirst().dudoso()).isTrue();
        }

        @Test
        @DisplayName("k distintos entre los puntos hacen dudoso al grupo")
        void kDistintos() {
            assertThat(proponer(conPuntos(punto("°C", "0.3", "2"), punto("°C", "0.1", "2.1")))
                    .incertidumbres().getFirst().dudoso()).isTrue();
        }

        @Test
        @DisplayName("2 y 2.00 son el mismo k")
        void kIguales() {
            assertThat(proponer(conPuntos(punto("°C", "0.3", "2"), punto("°C", "0.1", "2.00")))
                    .incertidumbres().getFirst().dudoso()).isFalse();
        }

        @Test
        @DisplayName("sin k, la U se propone pero dudosa y sin k")
        void sinK() {
            CertificateProposal.Uncertainty u = proponer(conPuntos(punto("°C", "0.3", null))).incertidumbres().getFirst();

            assertThat(u.incertidumbre()).isEqualByComparingTo("0.3");
            assertThat(u.factorCobertura()).isNull();
            assertThat(u.dudoso()).isTrue();
        }

        @Test
        @DisplayName("una unidad fuera del catálogo: sin unidad y dudosa (OTRA o un símbolo desconocido)")
        void unidadFuera() {
            List<CertificateProposal.Uncertainty> us = proponer(conPuntos(
                    new Point("OTRA", "mmHg", "100 mmHg", "0.5", "2", false, 2, Confidence.ALTA),
                    new Point("kPa", "kPa", "10 kPa", "0.1", "2", false, 2, Confidence.ALTA))).incertidumbres();

            assertThat(us).hasSize(2).allSatisfy(u -> {
                assertThat(u.idUnidad()).isNull();
                assertThat(u.dudoso()).isTrue();
            });
            assertThat(us.getFirst().unidadLeida()).isEqualTo("mmHg");
        }

        @Test
        @DisplayName("«%» es de dos unidades: solo, queda sin unidad y dudoso; con su magnitud, es la suya")
        void unSimboloDeDosUnidades() {
            List<UnitOption> conDosPorCiento = List.of(UnitOption.of(HUMEDAD, "%", "Humedad relativa", null, null),
                    UnitOption.of(CONCENTRACION, "%", "Concentración", null, null));

            List<CertificateProposal.Uncertainty> us = CertificateProposalRule.propose(conPuntos(
                    new Point("%", "%", "50 %", "1.5", "2", false, 2, Confidence.ALTA),
                    new Point("% (Humedad relativa)", "%HR", "60 %HR", "2.0", "2", false, 2, Confidence.ALTA),
                    new Point("% (Concentración)", "%", "21 %", "0.5", "2", false, 2, Confidence.ALTA)),
                    "TH-0000", conDosPorCiento, Set.of(), 3, HOY).orElseThrow().incertidumbres();

            assertThat(us).hasSize(3);
            assertThat(us.get(0).idUnidad()).isNull();
            assertThat(us.get(0).dudoso()).isTrue();
            assertThat(us.get(1).idUnidad()).isEqualTo(HUMEDAD);
            assertThat(us.get(1).dudoso()).isFalse();
            assertThat(us.get(2).idUnidad()).isEqualTo(CONCENTRACION);
        }

        @Test
        @DisplayName("una etiqueta o un símbolo que no está en la lista: sin unidad y dudoso")
        void unaUnidadQueNoEsta() {
            CertificateProposal.Uncertainty u = proponer(conPuntos(
                    new Point("°C (Humedad relativa)", "°C", "1", "0.1", "2", false, 2, Confidence.ALTA)))
                    .incertidumbres().getFirst();

            assertThat(u.idUnidad()).isNull();
            assertThat(u.dudoso()).isTrue();
        }

        @Test
        @DisplayName("ningún punto: ninguna incertidumbre")
        void ningunPunto() {
            assertThat(proponer(conPuntos()).incertidumbres()).isEmpty();
        }

        @Test
        @DisplayName("una U que no es un número, cero, negativa o que no cabe en la columna no se propone (R6)")
        void numerosQueNoSirven() {
            for (String malo : List.of("abc", "0", "-0.3", "0.0000001", "123456789", "1e999999999", "1".repeat(41))) {
                CertificateProposal.Uncertainty u = proponer(conPuntos(punto("°C", malo, "2"))).incertidumbres()
                        .getFirst();

                assertThat(u.incertidumbre()).as(malo).isNull();
                assertThat(u.dudoso()).as(malo).isTrue();
                assertThat(u.nota()).as(malo).isNotNull();
            }
        }

        @Test
        @DisplayName("una coma sola se lee como decimal; seis decimales y ocho enteros caben")
        void numerosQueSirven() {
            assertThat(proponer(conPuntos(punto("°C", "0,25", "2"))).incertidumbres().getFirst().incertidumbre())
                    .isEqualByComparingTo("0.25");
            assertThat(proponer(conPuntos(punto("°C", "12345678.123456", "2"))).incertidumbres().getFirst()
                    .incertidumbre()).isEqualByComparingTo("12345678.123456");
        }

        @Test
        @DisplayName("un k menor que 1 o que no cabe en la columna no se propone")
        void kQueNoSirve() {
            for (String malo : List.of("0.5", "100", "2.123")) {
                CertificateProposal.Uncertainty u = proponer(conPuntos(punto("°C", "0.3", malo))).incertidumbres()
                        .getFirst();

                assertThat(u.factorCobertura()).as(malo).isNull();
                assertThat(u.dudoso()).as(malo).isTrue();
            }
        }

        @Test
        @DisplayName("una U que no se lee entre otras que sí: la mayor de las que se leen, dudosa")
        void unaIlegible() {
            CertificateProposal.Uncertainty u = proponer(conPuntos(punto("°C", "x", "2"), punto("°C", "0.3", "2")))
                    .incertidumbres().getFirst();

            assertThat(u.incertidumbre()).isEqualByComparingTo("0.3");
            assertThat(u.dudoso()).isTrue();
        }
    }

    @Nested
    class NumerosDudosos {

        private CertificateProposal.Uncertainty uno(String u) {
            return proponer(conPuntos(punto("°C", u, "2"))).incertidumbres().getFirst();
        }

        private void leida(String u, String valor, boolean dudoso, String nota) {
            CertificateProposal.Uncertainty propuesta = uno(u);

            if (valor == null) {
                assertThat(propuesta.incertidumbre()).as(u).isNull();
            } else {
                assertThat(propuesta.incertidumbre()).as(u).isEqualByComparingTo(valor);
            }
            assertThat(propuesta.dudoso()).as(u).isEqualTo(dudoso);
            assertThat(propuesta.nota()).as(u).isEqualTo(nota);
        }

        private static final String SIN_NUMERO = "No se pudo leer el número de ningún punto";
        private static final String MILES = "Puede llevar un separador de miles: revise el número contra el PDF";

        @Test
        @DisplayName("«1,234» se propone como 1.234, dudoso, con la nota del separador de miles")
        void comaConTresCifras() {
            leida("1,234", "1.234", true, MILES);
        }

        @Test
        @DisplayName("«1.234» se propone como 1.234, dudoso, con la nota del separador de miles")
        void puntoConTresCifras() {
            leida("1.234", "1.234", true, MILES);
        }

        @Test
        @DisplayName("«0,123» no es ambiguo: la parte entera es cero")
        void ceroConTresCifras() {
            leida("0,123", "0.123", false, null);
        }

        @Test
        @DisplayName("«1.234,5» y «1,234.5», con dos separadores, no se leen")
        void dosSeparadores() {
            leida("1.234,5", null, true, SIN_NUMERO);
            leida("1,234.5", null, true, SIN_NUMERO);
        }

        @Test
        @DisplayName("«± 0,3» no se lee: el signo no es un número")
        void conMasMenos() {
            leida("± 0,3", null, true, SIN_NUMERO);
        }

        @Test
        @DisplayName("«3E-1» es 0.3, sin dudas")
        void notacionCientifica() {
            leida("3E-1", "0.3", false, null);
        }

        @Test
        @DisplayName("«0,3 %» no se lee: lleva la unidad")
        void conUnidad() {
            leida("0,3 %", null, true, SIN_NUMERO);
        }

        @Test
        @DisplayName("negativos y cero no se leen")
        void negativosYCero() {
            leida("-0.3", null, true, SIN_NUMERO);
            leida("0", null, true, SIN_NUMERO);
            leida("0.000", null, true, SIN_NUMERO);
        }

        @Test
        @DisplayName("«0.1234567» junto a «0.05»: se propone 0.05 y la nota dice que algún punto no se pudo leer")
        void unoIlegibleYOtroNo() {
            CertificateProposal.Uncertainty u = proponer(conPuntos(punto("°C", "0.1234567", "2"),
                    punto("°C", "0.05", "2"))).incertidumbres().getFirst();

            assertThat(u.incertidumbre()).isEqualByComparingTo("0.05");
            assertThat(u.dudoso()).isTrue();
            assertThat(u.nota()).isEqualTo("Algún punto no se pudo leer y no se tuvo en cuenta");
        }

        @Test
        @DisplayName("k distintos entre los puntos lo dicen en la nota")
        void kDistintos() {
            CertificateProposal.Uncertainty u = proponer(conPuntos(punto("°C", "0.3", "2"), punto("°C", "0.1", "2.1")))
                    .incertidumbres().getFirst();

            assertThat(u.incertidumbre()).isEqualByComparingTo("0.3");
            assertThat(u.dudoso()).isTrue();
            assertThat(u.nota()).isEqualTo("Los puntos traen factores de cobertura distintos");
        }
    }

    /** La U en la unidad en que el patrón se usa, convertida dentro de su magnitud (V78, C1 a C6). */
    @Nested
    class Conversion {

        private final UUID masa = UUID.randomUUID();
        private final UUID humedad = UUID.randomUUID();
        private final UUID temperatura = UUID.randomUUID();
        private final UnitOption mg = UnitOption.of(UUID.randomUUID(), "mg", "Masa", masa, new java.math.BigDecimal("0.001"));
        private final UnitOption g = UnitOption.of(UUID.randomUUID(), "g", "Masa", masa, java.math.BigDecimal.ONE);
        private final UnitOption kg = UnitOption.of(UUID.randomUUID(), "kg", "Masa", masa, new java.math.BigDecimal("1000"));
        private final UnitOption porCiento = UnitOption.of(UUID.randomUUID(), "%", "Humedad relativa", humedad,
                java.math.BigDecimal.ONE);
        private final UnitOption hr = UnitOption.of(UUID.randomUUID(), "%HR", "Humedad relativa", humedad,
                java.math.BigDecimal.ONE);
        private final UnitOption celsius = UnitOption.of(UUID.randomUUID(), "°C", "Temperatura", temperatura, null);
        private final List<UnitOption> catalogo = List.of(mg, g, kg, porCiento, hr, celsius);

        private Point en(UnitOption unidad, String u) {
            return new Point(unidad.etiqueta(), unidad.simbolo(), "punto de " + u, u, "2", false, 2, Confidence.ALTA);
        }

        private List<CertificateProposal.Uncertainty> proponer(java.util.Set<UUID> enUso, Point... puntos) {
            return CertificateProposalRule.propose(conPuntos(puntos), "TH-0000", catalogo, enUso, 3, HOY)
                    .orElseThrow().incertidumbres();
        }

        @Test
        @DisplayName("mg → g: 17 mg leídos, el patrón se usa en g: 0.017 g, con la nota y sin volverse dudosa")
        void miligramosAGramos() {
            assertThat(proponer(java.util.Set.of(g.id()), en(mg, "17"))).singleElement().satisfies(u -> {
                assertThat(u.idUnidad()).isEqualTo(g.id());
                assertThat(u.incertidumbre()).isEqualByComparingTo("0.017");
                assertThat(u.unidadLeida()).isEqualTo("mg");
                assertThat(u.factorCobertura()).isEqualByComparingTo("2");
                assertThat(u.pagina()).isEqualTo(2);
                assertThat(u.dudoso()).isFalse();
                assertThat(u.nota()).isEqualTo("Convertida desde 17 mg");
            });
        }

        @Test
        @DisplayName("g → g y kg: una fila por unidad en uso; la de la unidad leída, sin nota")
        void gramosAGramosYKilos() {
            List<CertificateProposal.Uncertainty> filas = proponer(java.util.Set.of(g.id(), kg.id()), en(g, "0.17"));

            assertThat(filas).extracting(CertificateProposal.Uncertainty::idUnidad).containsExactly(g.id(), kg.id());
            assertThat(filas.get(0).incertidumbre()).isEqualByComparingTo("0.17");
            assertThat(filas.get(0).nota()).isNull();
            assertThat(filas.get(1).incertidumbre()).isEqualByComparingTo("0.00017");
            assertThat(filas.get(1).nota()).isEqualTo("Convertida desde 0,17 g");
            assertThat(filas).allSatisfy(u -> assertThat(u.dudoso()).isFalse());
        }

        @Test
        @DisplayName("«83 mg» para un patrón usado en g y kg: 0.083 g y 0.000083 kg, las dos convertidas desde 83 mg")
        void ochentaYTresMiligramos() {
            List<CertificateProposal.Uncertainty> filas = proponer(java.util.Set.of(g.id(), kg.id()), en(mg, "83"));

            assertThat(filas).hasSize(2);
            assertThat(filas.get(0).idUnidad()).isEqualTo(g.id());
            assertThat(filas.get(0).incertidumbre()).isEqualByComparingTo("0.083");
            assertThat(filas.get(1).idUnidad()).isEqualTo(kg.id());
            assertThat(filas.get(1).incertidumbre()).isEqualByComparingTo("0.000083");
            assertThat(filas).allSatisfy(u -> {
                assertThat(u.nota()).isEqualTo("Convertida desde 83 mg");
                assertThat(u.dudoso()).isFalse();
                assertThat(u.unidadLeida()).isEqualTo("mg");
            });
        }

        @Test
        @DisplayName("«1,7 mg» en kg no cabe en seis decimales: se redondea hacia arriba, dudosa y con nota (C4)")
        void redondeoHaciaArriba() {
            assertThat(proponer(java.util.Set.of(kg.id()), en(mg, "1,7"))).singleElement().satisfies(u -> {
                assertThat(u.idUnidad()).isEqualTo(kg.id());
                assertThat(u.incertidumbre()).isEqualByComparingTo("0.000002");
                assertThat(u.dudoso()).isTrue();
                assertThat(u.nota()).isEqualTo("Convertida desde 1,7 mg, redondeada hacia arriba");
            });
        }

        @Test
        @DisplayName("una conversión que no cabe en ocho cifras enteras queda sin U, dudosa (C4)")
        void noCabe() {
            assertThat(proponer(java.util.Set.of(mg.id()), en(kg, "1000"))).singleElement().satisfies(u -> {
                assertThat(u.idUnidad()).isEqualTo(mg.id());
                assertThat(u.incertidumbre()).isNull();
                assertThat(u.dudoso()).isTrue();
                assertThat(u.nota()).startsWith("Convertida desde 1000 kg");
            });
        }

        @Test
        @DisplayName("«0,17 g» y «83 mg» en un certificado son un grupo, y gana 0,17 g (C1)")
        void mezclados() {
            assertThat(proponer(java.util.Set.of(g.id()), en(mg, "83"), en(g, "0,17"))).singleElement()
                    .satisfies(u -> {
                        assertThat(u.idUnidad()).isEqualTo(g.id());
                        assertThat(u.incertidumbre()).isEqualByComparingTo("0.17");
                        assertThat(u.puntosLeidos()).isEqualTo(2);
                        assertThat(u.unidadLeida()).isEqualTo("g");
                        assertThat(u.nota()).isNull();
                    });
        }

        @Test
        @DisplayName("un patrón que no se usa en esa magnitud conserva la unidad leída (C2)")
        void sinUsoEnLaMagnitud() {
            assertThat(proponer(java.util.Set.of(celsius.id()), en(mg, "83"))).singleElement().satisfies(u -> {
                assertThat(u.idUnidad()).isEqualTo(mg.id());
                assertThat(u.incertidumbre()).isEqualByComparingTo("83");
                assertThat(u.nota()).isNull();
            });
        }

        @Test
        @DisplayName("una unidad leída sin factor, °C, va como hoy aunque el patrón se use en otras")
        void sinFactor() {
            assertThat(proponer(java.util.Set.of(g.id(), kg.id()), en(celsius, "0.3"))).singleElement()
                    .satisfies(u -> {
                        assertThat(u.idUnidad()).isEqualTo(celsius.id());
                        assertThat(u.incertidumbre()).isEqualByComparingTo("0.3");
                        assertThat(u.nota()).isNull();
                    });
        }

        @Test
        @DisplayName("«% (Humedad relativa)» leído y %HR en uso: la fila va en %HR")
        void porCientoAHumedad() {
            assertThat(proponer(java.util.Set.of(hr.id()), en(porCiento, "1.5"))).singleElement().satisfies(u -> {
                assertThat(u.idUnidad()).isEqualTo(hr.id());
                assertThat(u.incertidumbre()).isEqualByComparingTo("1.5");
                assertThat(u.dudoso()).isFalse();
                assertThat(u.nota()).isEqualTo("Convertida desde 1,5 %");
            });
        }

        @Test
        @DisplayName("lo dudoso del grupo sigue dudoso en todas sus filas (C5)")
        void dudosoEnTodas() {
            Point bajo = new Point(mg.etiqueta(), "mg", "50 g", "83", "2", false, 2, Confidence.BAJA);

            assertThat(proponer(java.util.Set.of(g.id(), kg.id()), bajo)).hasSize(2)
                    .allSatisfy(u -> assertThat(u.dudoso()).isTrue());
        }

        @Test
        @DisplayName("sin número que convertir, una sola fila en la unidad leída")
        void todosRelativos() {
            assertThat(proponer(java.util.Set.of(g.id(), kg.id()),
                    new Point(mg.etiqueta(), "mg", "1", "0.5", "2", true, 2, Confidence.ALTA))).singleElement()
                    .satisfies(u -> {
                        assertThat(u.idUnidad()).isEqualTo(mg.id());
                        assertThat(u.incertidumbre()).isNull();
                        assertThat(u.nota()).isEqualTo("Viene como porcentaje de la lectura");
                    });
        }

        @Test
        @DisplayName("la IA elige «mg» y el certificado dice «g»: la nota dice desde qué se convirtió y la fila sale dudosa")
        void unidadElegidaDistintaDeLaEscrita() {
            Point punto = new Point(mg.etiqueta(), "g", "50 g", "0,17", "2", false, 2, Confidence.ALTA);

            assertThat(proponer(java.util.Set.of(g.id()), punto)).singleElement().satisfies(u -> {
                assertThat(u.idUnidad()).isEqualTo(g.id());
                assertThat(u.incertidumbre()).isEqualByComparingTo("0.00017");
                assertThat(u.dudoso()).isTrue();
                assertThat(u.nota()).contains("La unidad leída (mg) no es la escrita en el certificado (g)")
                        .contains("Convertida desde 0,17 mg");
            });
        }

        @Test
        @DisplayName("sin conversión también: la unidad escrita que no es la elegida vuelve dudoso al grupo")
        void distintaSinConversion() {
            Point punto = new Point(g.etiqueta(), "kg", "5 kg", "0,17", "2", false, 2, Confidence.ALTA);

            assertThat(proponer(java.util.Set.of(), punto)).singleElement().satisfies(u -> {
                assertThat(u.idUnidad()).isEqualTo(g.id());
                assertThat(u.dudoso()).isTrue();
                assertThat(u.nota()).isEqualTo("La unidad leída (g) no es la escrita en el certificado (kg)");
            });
        }

        @Test
        @DisplayName("«%Hr», «% hr» y «%HR» escritos son el %HR o el % de la humedad: no hay duda")
        void porCientoHumedadEscrito() {
            for (String escrita : List.of("%Hr", "% hr", "%HR")) {
                Point punto = new Point(hr.etiqueta(), escrita, "50 %", "1.5", "2", false, 2, Confidence.ALTA);
                assertThat(proponer(java.util.Set.of(), punto)).as(escrita).singleElement()
                        .satisfies(u -> assertThat(u.dudoso()).isFalse());

                Point enPorCiento = new Point(porCiento.etiqueta(), escrita, "50 %", "1.5", "2", false, 2,
                        Confidence.ALTA);
                assertThat(proponer(java.util.Set.of(), enPorCiento)).as("% " + escrita).singleElement()
                        .satisfies(u -> assertThat(u.dudoso()).isFalse());
            }
        }

        @Test
        @DisplayName("«ºC» escrito con el ordinal es el °C del catálogo")
        void ordinalPorGrado() {
            Point punto = new Point(celsius.etiqueta(), "ºC", "40 ºC", "0.3", "2", false, 2, Confidence.ALTA);

            assertThat(proponer(java.util.Set.of(), punto)).singleElement()
                    .satisfies(u -> assertThat(u.dudoso()).isFalse());
        }
    }
}
