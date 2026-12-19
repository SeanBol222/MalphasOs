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
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Cómo lee la regla de la propuesta los números que la IA copia del certificado (QA, V77). Lo peor que puede hacer
 * esta función es proponer en silencio un número equivocado: un número que se deja leer de una sola manera se
 * propone; uno que no, queda nulo y el grupo se marca para revisar. Los números son inventados.
 */
class CertificateProposalNumbersQaTest {

    private static final UUID CELSIUS = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final List<UnitOption> UNIDADES = List.of(UnitOption.of(CELSIUS, "°C", "Temperatura", null, null));
    private static final LocalDate HOY = LocalDate.of(2026, 12, 19);

    private static CertificateProposal.Uncertainty unPunto(String u, String k) {
        Point punto = new Point("°C", "°C", "40 °C", u, k, false, 1, Confidence.ALTA);
        CertificateExtraction leido = new CertificateExtraction(true, new Field("TH-1", 1, Confidence.ALTA),
                new Field("LE-1", 1, Confidence.ALTA), Field.VACIO, Field.VACIO, Field.VACIO, Field.VACIO,
                List.of(punto), 10, 10);

        CertificateProposal propuesta = CertificateProposalRule.propose(leido, "TH-1", UNIDADES, Set.of(), 3, HOY).orElseThrow();
        assertThat(propuesta.incertidumbres()).hasSize(1);
        return propuesta.incertidumbres().getFirst();
    }

    @ParameterizedTest(name = "«{0}» se propone como {1}")
    @CsvSource(delimiter = '|', value = {
        "0.30|0.30",
        "0,30|0.30",
        " 0.30 |0.30",
        "3E-1|0.3",
        "0.000001|0.000001",
        "12345678.5|12345678.5",
    })
    @DisplayName("un número que solo se lee de una manera se propone tal cual, sin marca")
    void seLeeDeUnaSolaManera(String texto, String esperado) {
        CertificateProposal.Uncertainty u = unPunto(texto, "2");

        assertThat(u.incertidumbre()).isEqualByComparingTo(new BigDecimal(esperado));
        assertThat(u.factorCobertura()).isEqualByComparingTo("2");
        assertThat(u.dudoso()).isFalse();
    }

    @ParameterizedTest(name = "«{0}» no se propone")
    @ValueSource(strings = {"1.234,5", "1,234.5", "1 234,5", "± 0,3", "±0.3", "0,3 %", "0.3 °C", "-0.3", "0", "0.000",
        "-0", "0.0000001", "123456789", "1E+9", "NaN", "Infinity", "0x1", "0.3 ± 0.1", "k=2", "", "  ", "0..3",
        "1E-400", "1E+400"})
    @DisplayName("lo que no es un número positivo de una sola lectura queda nulo y el grupo se marca para revisar")
    void noSePropone(String texto) {
        CertificateProposal.Uncertainty u = unPunto(texto, "2");

        assertThat(u.incertidumbre()).isNull();
        assertThat(u.factorCobertura()).isNull();
        assertThat(u.dudoso()).isTrue();
        assertThat(u.nota()).isNotBlank();
    }

    @ParameterizedTest(name = "el k «{0}» no se propone")
    @ValueSource(strings = {"k=2", "k = 2", "0.5", "0", "-2", "100", "2.005", "", "dos"})
    @DisplayName("un k que no es un número desde 1 que quepa en numeric(4,2) deja el grupo para revisar")
    void unKQueNoSirve(String k) {
        CertificateProposal.Uncertainty u = unPunto("0.30", k);

        assertThat(u.incertidumbre()).isEqualByComparingTo("0.30");
        assertThat(u.factorCobertura()).isNull();
        assertThat(u.dudoso()).isTrue();
    }

    @Test
    @DisplayName("con coma decimal el k también se lee: «2,0» es 2")
    void kConComa() {
        CertificateProposal.Uncertainty u = unPunto("0,30", "2,0");

        assertThat(u.factorCobertura()).isEqualByComparingTo("2");
        assertThat(u.dudoso()).isFalse();
    }

    @Test
    @DisplayName("el k propuesto es el del punto de la mayor U, no el del primero, aunque los k distintos lo marquen")
    void elKDelPuntoElegido() {
        List<Point> puntos = List.of(
                new Point("°C", "°C", "15 °C", "0.25", "2", false, 1, Confidence.ALTA),
                new Point("°C", "°C", "40 °C", "0.30", "2.1", false, 2, Confidence.ALTA),
                new Point("°C", "°C", "25 °C", "0.26", "2", false, 3, Confidence.ALTA));
        CertificateExtraction leido = new CertificateExtraction(true, new Field("TH-1", 1, Confidence.ALTA),
                new Field("LE-1", 1, Confidence.ALTA), Field.VACIO, Field.VACIO, Field.VACIO, Field.VACIO, puntos,
                10, 10);

        CertificateProposal.Uncertainty u = CertificateProposalRule.propose(leido, "TH-1", UNIDADES, Set.of(), 3, HOY)
                .orElseThrow().incertidumbres().getFirst();

        assertThat(u.incertidumbre()).isEqualByComparingTo("0.30");
        assertThat(u.factorCobertura()).isEqualByComparingTo("2.1");
        assertThat(u.pagina()).isEqualTo(2);
        assertThat(u.punto()).isEqualTo("40 °C");
        assertThat(u.puntosLeidos()).isEqualTo(3);
        assertThat(u.dudoso()).isTrue();
    }

    @ParameterizedTest(name = "«{0}» se propone como {1}, marcado: puede llevar separador de miles")
    @CsvSource(delimiter = '|', value = {"1,234|1.234", "1.234|1.234", "+2,500|2.5"})
    @DisplayName("un número que puede leerse con separador de miles se propone, pero marcado para revisar con su nota")
    void separadorDeMiles(String texto, String esperado) {
        CertificateProposal.Uncertainty u = unPunto(texto, "2");

        assertThat(u.incertidumbre()).isEqualByComparingTo(new BigDecimal(esperado));
        assertThat(u.dudoso()).isTrue();
        assertThat(u.nota()).contains("separador de miles");
    }

    @Test
    @DisplayName("«0,250» y «0.123» no tienen parte entera: no se marcan como posible separador de miles")
    void sinParteEnteraNoEsMiles() {
        assertThat(unPunto("0,250", "2").dudoso()).isFalse();
        assertThat(unPunto("0.123", "2").dudoso()).isFalse();
    }

    @Test
    @DisplayName("un símbolo que es de dos unidades del catálogo no se adivina: sin unidad y dudoso")
    void simboloAmbiguo() {
        List<UnitOption> dos = List.of(UnitOption.of(UUID.randomUUID(), "%", "Humedad relativa", null, null),
                UnitOption.of(UUID.randomUUID(), "%", "Concentración", null, null));
        Point punto = new Point("%", "%HR", "80 %HR", "1.8", "2", false, 2, Confidence.ALTA);
        CertificateExtraction leido = new CertificateExtraction(true, new Field("TH-1", 1, Confidence.ALTA),
                new Field("LE-1", 1, Confidence.ALTA), Field.VACIO, Field.VACIO, Field.VACIO, Field.VACIO,
                List.of(punto), 10, 10);

        CertificateProposal.Uncertainty u = CertificateProposalRule.propose(leido, "TH-1", dos, Set.of(), 3, HOY)
                .orElseThrow().incertidumbres().getFirst();
        assertThat(u.idUnidad()).isNull();
        assertThat(u.dudoso()).isTrue();

        Point porEtiqueta = new Point("% (Humedad relativa)", "%HR", "80 %HR", "1.8", "2", false, 2, Confidence.ALTA);
        CertificateProposal.Uncertainty bien = CertificateProposalRule.propose(new CertificateExtraction(true,
                        new Field("TH-1", 1, Confidence.ALTA), new Field("LE-1", 1, Confidence.ALTA), Field.VACIO,
                        Field.VACIO, Field.VACIO, Field.VACIO, List.of(porEtiqueta), 10, 10), "TH-1", dos, Set.of(), 3, HOY)
                .orElseThrow().incertidumbres().getFirst();
        assertThat(bien.idUnidad()).isEqualTo(dos.getFirst().id());
        assertThat(bien.dudoso()).isFalse();
    }

    @Test
    @DisplayName("dos unidades con la misma etiqueta —mismo símbolo y misma magnitud— tampoco se adivinan")
    void etiquetaRepetida() {
        List<UnitOption> gemelas = List.of(UnitOption.of(UUID.randomUUID(), "mL", "Volumen", null, null),
                UnitOption.of(UUID.randomUUID(), "mL", "Volumen", null, null));
        Point punto = new Point("mL (Volumen)", "mL", "5 mL", "0.02", "2", false, 1, Confidence.ALTA);
        CertificateExtraction leido = new CertificateExtraction(true, new Field("TH-1", 1, Confidence.ALTA),
                new Field("LE-1", 1, Confidence.ALTA), Field.VACIO, Field.VACIO, Field.VACIO, Field.VACIO,
                List.of(punto), 10, 10);

        CertificateProposal.Uncertainty u = CertificateProposalRule.propose(leido, "TH-1", gemelas, Set.of(), 3, HOY)
                .orElseThrow().incertidumbres().getFirst();
        assertThat(u.idUnidad()).isNull();
        assertThat(u.dudoso()).isTrue();
    }
}
