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
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * La U propuesta en la unidad en que el patrón se usa (QA, V78, reglas C1 a C6). La tabla de conversiones es la misma,
 * literal, que la de la pantalla (conversion-de-unidades.spec.ts): si el servidor y la pantalla dejan de escribir el
 * mismo número, falla al menos uno de los dos lados. Los factores son los de V78; los datos, inventados.
 */
class UnitConversionProposalQaTest {

    private static final UUID MASA = UUID.fromString("00000000-0000-0000-0000-00000000aa55");
    private static final UUID PRESION = UUID.fromString("00000000-0000-0000-0000-00000000b4e5");
    private static final UUID HUMEDAD = UUID.fromString("00000000-0000-0000-0000-000000000c0d");
    private static final UUID TEMPERATURA = UUID.fromString("00000000-0000-0000-0000-00000000de40");

    private static final Map<String, UnitOption> U = Map.of(
            "mg", unidad("mg", "Masa", MASA, "0.001"),
            "g", unidad("g", "Masa", MASA, "1"),
            "kg", unidad("kg", "Masa", MASA, "1000"),
            "mmHg", unidad("mmHg", "Presión", PRESION, "133.322387415"),
            "kPa", unidad("kPa", "Presión", PRESION, "1000"),
            "psi", unidad("psi", "Presión", PRESION, "6894.757293168"),
            "%", unidad("%", "Humedad relativa", HUMEDAD, "1"),
            "%HR", unidad("%HR", "Humedad relativa", HUMEDAD, "1"),
            "°C", unidad("°C", "Temperatura", TEMPERATURA, null));
    private static final List<UnitOption> CATALOGO = List.copyOf(U.values());
    private static final LocalDate HOY = LocalDate.of(2026, 12, 19);

    private static UnitOption unidad(String simbolo, String magnitud, UUID idMagnitud, String factor) {
        return UnitOption.of(UUID.nameUUIDFromBytes(simbolo.getBytes()), simbolo, magnitud, idMagnitud,
                factor == null ? null : new BigDecimal(factor));
    }

    private static Point punto(String unidad, String escrita, String u, String k, int pagina) {
        return new Point(unidad, escrita, "punto " + pagina, u, k, false, pagina, Confidence.ALTA);
    }

    private static List<CertificateProposal.Uncertainty> proponer(Set<String> enUso, Point... puntos) {
        CertificateExtraction leido = new CertificateExtraction(true, new Field("PE-1", 1, Confidence.ALTA),
                new Field("LE-1", 1, Confidence.ALTA), Field.VACIO, Field.VACIO, Field.VACIO, Field.VACIO,
                List.of(puntos), 10, 10);
        Set<UUID> ids = Set.copyOf(enUso.stream().map(s -> U.get(s).id()).toList());

        return CertificateProposalRule.propose(leido, "PE-1", CATALOGO, ids, 5, HOY).orElseThrow().incertidumbres();
    }

    private static String texto(BigDecimal valor) {
        BigDecimal limpio = valor.stripTrailingZeros();
        return (limpio.scale() < 0 ? limpio.setScale(0) : limpio).toPlainString().replace('.', ',');
    }

    @ParameterizedTest(name = "{0} {1} en {2}: «{3}»")
    @CsvSource(delimiter = '|', value = {
        "1.7|mg|kg|0,000002|true",
        "2.5|mmHg|kPa|0,333306|true",
        "1|kPa|psi|0,145038|true",
        "0.17|g|kg|0,00017|false",
        "83|mg|g|0,083|false",
    })
    @DisplayName("el servidor escribe el mismo número que la pantalla, y redondea hacia arriba marcando la fila")
    void laMismaTablaQueLaPantalla(String u, String desde, String hacia, String esperado, boolean redondeada) {
        List<CertificateProposal.Uncertainty> filas = proponer(Set.of(hacia), punto(desde, desde, u, "2", 2));

        assertThat(filas).hasSize(1);
        CertificateProposal.Uncertainty fila = filas.getFirst();
        assertThat(fila.idUnidad()).isEqualTo(U.get(hacia).id());
        assertThat(texto(fila.incertidumbre())).isEqualTo(esperado);
        assertThat(fila.dudoso()).isEqualTo(redondeada);
        assertThat(fila.nota()).contains("Convertida desde " + u.replace('.', ',') + " " + desde);
        assertThat(fila.nota().contains("redondeada hacia arriba")).isEqualTo(redondeada);
        assertThat(fila.unidadLeida()).isEqualTo(desde);
    }

    @Test
    @DisplayName("un certificado con puntos en mg y en g compara en gramos: gana 0,17 g a 83 mg, con su k y su página")
    void mgYgMezclados() {
        Point mg = punto("mg", "mg", "83", "2", 1);
        Point g = punto("g", "g", "0.17", "2.1", 3);

        CertificateProposal.Uncertainty enG = proponer(Set.of("g"), mg, g).getFirst();
        assertThat(enG.idUnidad()).isEqualTo(U.get("g").id());
        assertThat(enG.incertidumbre()).isEqualByComparingTo("0.17");
        assertThat(enG.factorCobertura()).isEqualByComparingTo("2.1");
        assertThat(enG.pagina()).isEqualTo(3);
        assertThat(enG.puntosLeidos()).isEqualTo(2);

        List<CertificateProposal.Uncertainty> enGyKg = proponer(Set.of("g", "kg"), mg, g);
        assertThat(enGyKg).extracting(CertificateProposal.Uncertainty::idUnidad)
                .containsExactly(U.get("g").id(), U.get("kg").id());
        assertThat(enGyKg.get(1).incertidumbre()).isEqualByComparingTo("0.00017");
        assertThat(enGyKg.get(1).nota()).contains("Convertida desde 0,17 g");
        // k distintos: las dos filas, dudosas (C5).
        assertThat(enGyKg).allMatch(CertificateProposal.Uncertainty::dudoso);
    }

    @Test
    @DisplayName("un patrón que no se usa en masa: la U queda en la unidad leída, sin convertir ni nota")
    void sinUsoEnEsaMagnitud() {
        List<CertificateProposal.Uncertainty> filas = proponer(Set.of("°C", "kPa"), punto("mg", "mg", "83", "2", 1));

        assertThat(filas).hasSize(1);
        assertThat(filas.getFirst().idUnidad()).isEqualTo(U.get("mg").id());
        assertThat(filas.getFirst().incertidumbre()).isEqualByComparingTo("83");
        assertThat(filas.getFirst().nota()).isNull();
        assertThat(filas.getFirst().dudoso()).isFalse();
    }

    @Test
    @DisplayName("«%Hr» leído como «% (Humedad relativa)» con %HR en uso: una fila en %HR, sin marcarla por la escritura")
    void porcentajeDeHumedad() {
        List<CertificateProposal.Uncertainty> filas = proponer(Set.of("%HR"),
                punto("% (Humedad relativa)", "%Hr", "1.8", "2", 2));

        assertThat(filas).hasSize(1);
        assertThat(filas.getFirst().idUnidad()).isEqualTo(U.get("%HR").id());
        assertThat(filas.getFirst().incertidumbre()).isEqualByComparingTo("1.8");
        assertThat(filas.getFirst().dudoso()).isFalse();
    }

    @Test
    @DisplayName("la IA escoge «mg» y el certificado escribe «g»: la fila sale dudosa y la nota dice desde qué se convirtió")
    void unidadEscogidaDistintaDeLaEscrita() {
        CertificateProposal.Uncertainty fila = proponer(Set.of("g"), punto("mg", "g", "0.17", "2", 1)).getFirst();

        assertThat(fila.dudoso()).isTrue();
        assertThat(fila.incertidumbre()).isEqualByComparingTo("0.00017");
        assertThat(fila.nota()).contains("(mg)").contains("(g)").contains("Convertida desde 0,17 mg");
    }

    @Test
    @DisplayName("un grupo dudoso sigue dudoso en cada unidad a la que se convierte (C5); convertir solo no marca")
    void dudosoEnTodasLasFilas() {
        Point bajo = new Point("mg", "mg", "punto 1", "80", "2", false, 1, Confidence.BAJA);
        assertThat(proponer(Set.of("g", "kg"), bajo)).hasSize(2).allMatch(CertificateProposal.Uncertainty::dudoso);
        assertThat(proponer(Set.of("g"), punto("mg", "mg", "80", "2", 1)).getFirst().dudoso()).isFalse();
    }

    @Test
    @DisplayName("una unidad sin factor (°C) no se convierte ni se agrupa con otra: una fila en °C")
    void temperaturaSinFactor() {
        List<CertificateProposal.Uncertainty> filas = proponer(Set.of("°C"), punto("°C", "°C", "0.3", "2", 1));

        assertThat(filas).hasSize(1);
        assertThat(filas.getFirst().idUnidad()).isEqualTo(U.get("°C").id());
        assertThat(filas.getFirst().nota()).isNull();
    }

    @Test
    @DisplayName("una unidad en uso de la misma magnitud pero sin factor no es destino: no sale una fila sin número")
    void destinoSinFactor() {
        UnitOption microgramo = unidad("µg", "Masa", MASA, null);
        List<UnitOption> catalogo = new java.util.ArrayList<>(CATALOGO);
        catalogo.add(microgramo);
        CertificateExtraction leido = new CertificateExtraction(true, new Field("PE-1", 1, Confidence.ALTA),
                new Field("LE-1", 1, Confidence.ALTA), Field.VACIO, Field.VACIO, Field.VACIO, Field.VACIO,
                List.of(punto("mg", "mg", "83", "2", 1)), 10, 10);

        List<CertificateProposal.Uncertainty> filas = CertificateProposalRule.propose(leido, "PE-1", catalogo,
                Set.of(microgramo.id(), U.get("g").id()), 5, HOY).orElseThrow().incertidumbres();

        assertThat(filas).extracting(CertificateProposal.Uncertainty::idUnidad).containsExactly(U.get("g").id());
        assertThat(filas).allMatch(f -> f.incertidumbre() != null);
    }
}
