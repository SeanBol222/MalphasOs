package com.malphasos.malphasos.report.domain.serviceReport.calibration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.report.domain.serviceReport.calibration.GumCalculator.PointResult;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.GumCalculator.PrintedPoint;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

@DisplayName("GumCalculator: error, desviacion, incertidumbre GUM y conformidad")
class GumCalculatorTest {

    private static BigDecimal d(String valor) {
        return new BigDecimal(valor);
    }

    private static List<BigDecimal> repetido(String valor, int veces) {
        return Collections.nCopies(veces, d(valor));
    }

    private static BigDecimal dosDecimales(BigDecimal valor) {
        return valor.setScale(2, RoundingMode.HALF_UP);
    }

    @Nested
    @DisplayName("La desviacion estandar de la muestra")
    class Desviacion {

        @Test
        @DisplayName("ocho lecturas de 20,5 y dos de 20,4 dan x = 20,48 y s = 0,042, la del ejemplo de la skill")
        void ejemploDeLaSkill() {
            List<BigDecimal> lecturas = new java.util.ArrayList<>(repetido("20.5", 8));
            lecturas.addAll(repetido("20.4", 2));

            PointResult punto =
                    GumCalculator.point(d("20.5"), lecturas, d("0.5"), d("0.1"), false, d("0.01"));
            PrintedPoint impreso = GumCalculator.printed(punto);

            assertThat(punto.media()).isEqualByComparingTo("20.48");
            assertThat(punto.error()).isEqualByComparingTo("-0.02");
            assertThat(punto.lecturas()).isEqualTo(10);
            // Divide por n - 1: con n daria 0,0400, que es lo que hace STDEV.P.
            assertThat(impreso.desviacion()).isEqualByComparingTo("0.042");
        }

        @Test
        @DisplayName("diez lecturas iguales dan s = 0 y aun asi U no es cero")
        void sinDispersionLaIncertidumbreNoEsCero() {
            PointResult punto =
                    GumCalculator.point(d("19.4"), repetido("19.4", 10), d("0.5"), d("0.1"), false, d("0.15"));

            assertThat(punto.desviacion()).isEqualByComparingTo("0");
            assertThat(punto.uRepetibilidad()).isEqualByComparingTo("0");
            assertThat(punto.uExpandida().signum()).isPositive();
        }

        @Test
        @DisplayName("con una sola lectura no hay desviacion ni componente de repetibilidad")
        void unaLectura() {
            PointResult punto =
                    GumCalculator.point(d("100"), List.of(d("100.2")), d("1"), d("0.1"), false, d("0.05"));

            assertThat(punto.desviacion()).isNull();
            assertThat(punto.uRepetibilidad()).isEqualByComparingTo("0");
        }
    }

    @Nested
    @DisplayName("La incertidumbre combinada en cuadratura, con k = 2")
    class Incertidumbre {

        @Test
        @DisplayName("termometro: U del patron 0,30 con k = 2 y resolucion 0,1 dan U = 0,31")
        void temperatura() {
            BigDecimal uPatron = GumCalculator.uStandard(d("0.30"), d("2"));

            PointResult punto = GumCalculator.point(d("19.4"), repetido("19.4", 10), d("0.5"), d("0.1"), false, uPatron);

            assertThat(dosDecimales(punto.uExpandida())).isEqualByComparingTo("0.31");
            assertThat(GumCalculator.printed(punto).uExpandida()).isEqualByComparingTo("0.31");
        }

        @Test
        @DisplayName("higrometro: U del patron 2,01 con k = 2 y resolucion 1 dan U = 2,09")
        void humedad() {
            BigDecimal uPatron = GumCalculator.uStandard(d("2.01"), d("2"));

            PointResult punto = GumCalculator.point(d("53"), repetido("53", 10), d("3"), d("1"), false, uPatron);

            assertThat(dosDecimales(punto.uExpandida())).isEqualByComparingTo("2.09");
        }

        @Test
        @DisplayName("bascula: diez lecturas iguales con la resolucion contada dos veces dan U = 0,08")
        void bascula() {
            BigDecimal uPatron = GumCalculator.uStandard(d("0.002"), d("2"));

            PointResult punto = GumCalculator.point(d("100"), repetido("100.0", 10), d("0.2"), d("0.1"), true, uPatron);

            assertThat(dosDecimales(punto.uExpandida())).isEqualByComparingTo("0.08");
            assertThat(punto.uResolucionEnCero()).isEqualByComparingTo(punto.uResolucion());
        }

        @Test
        @DisplayName("la resolucion en el cero solo entra si el parametro la declara")
        void sinResolucionEnCero() {
            PointResult con = GumCalculator.point(d("100"), repetido("100", 4), d("1"), d("0.1"), true, d("0.001"));
            PointResult sin = GumCalculator.point(d("100"), repetido("100", 4), d("1"), d("0.1"), false, d("0.001"));

            assertThat(sin.uResolucionEnCero()).isEqualByComparingTo("0");
            assertThat(con.uExpandida()).isGreaterThan(sin.uExpandida());
        }

        @Test
        @DisplayName("las componentes se suman en cuadratura, no se multiplican como hacian las hojas viejas")
        void cuadratura() {
            // u_A = s/raiz(n) con s = 0,1 y n = 4 es 0,05; u_std = 0,12; u_res = 0,1/(2 raiz 3) = 0,028868
            List<BigDecimal> lecturas = List.of(d("10.0"), d("10.0"), d("10.2"), d("10.2"));
            PointResult punto = GumCalculator.point(d("10"), lecturas, d("1"), d("0.1"), false, d("0.12"));

            double esperada = 2 * Math.sqrt(Math.pow(0.11547005 / 2, 2) + Math.pow(0.12, 2)
                    + Math.pow(0.1 / (2 * Math.sqrt(3)), 2));

            assertThat(punto.uExpandida().doubleValue()).isCloseTo(esperada, org.assertj.core.data.Offset.offset(1e-6));
            // La multiplicacion de las hojas viejas daba algo del orden de 1e-4.
            assertThat(punto.uExpandida()).isGreaterThan(d("0.2"));
        }

        @Test
        @DisplayName("uStandard divide la U del certificado entre su k")
        void uEstandar() {
            assertThat(GumCalculator.uStandard(d("0.30"), d("2"))).isEqualByComparingTo("0.15");
            assertThat(GumCalculator.uStandard(d("0.30"), d("2.1"))).isLessThan(d("0.15"));
        }

        @Test
        @DisplayName("un k menor que 1 o una U negativa se rechazan")
        void uEstandarInvalida() {
            assertThatThrownBy(() -> GumCalculator.uStandard(d("0.30"), d("0.9")))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> GumCalculator.uStandard(d("-0.1"), d("2")))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("La conformidad por aceptacion simple")
    class Conformidad {

        @Test
        @DisplayName("|E| igual al EMP es conforme: el limite cuenta")
        void enElLimite() {
            PointResult punto = GumCalculator.point(d("10"), List.of(d("10.5")), d("0.5"), d("0.1"), false, d("0.01"));

            assertThat(punto.conforme()).isTrue();
        }

        @Test
        @DisplayName("|E| mayor que el EMP no es conforme, con error positivo y con negativo")
        void fueraDeLimite() {
            assertThat(GumCalculator.point(d("10"), List.of(d("10.6")), d("0.5"), d("0.1"), false, d("0.01"))
                            .conforme())
                    .isFalse();
            assertThat(GumCalculator.point(d("10"), List.of(d("9.4")), d("0.5"), d("0.1"), false, d("0.01"))
                            .conforme())
                    .isFalse();
        }

        @Test
        @DisplayName("en el borde de la repetibilidad se decide sin pasar por la media redondeada")
        void bordeExacto() {
            // La media es 10,0333... y su error 0,0333... es mayor que 0,033333333333333333 (18 tres), pero con
            // 20 cifras la media sale 10,033333333333333333 y el error calculado seria igual al EMP.
            List<BigDecimal> lecturas = List.of(d("10.0"), d("10.0"), d("10.1"));

            PointResult punto = GumCalculator.point(
                    d("10"), lecturas, d("0.033333333333333333"), d("0.01"), false, d("0.001"));

            assertThat(punto.conforme()).isFalse();
        }

        @Test
        @DisplayName("el punto se marca con * cuando |E| + U pasa del EMP aunque |E| no pase")
        void marcado() {
            // E = 0,4 y U ~ 0,2: conforme, y 0,4 + 0,2 > 0,5.
            PointResult punto = GumCalculator.point(d("10"), List.of(d("10.4")), d("0.5"), d("0.1"), false, d("0.1"));

            assertThat(punto.conforme()).isTrue();
            assertThat(punto.marcado()).isTrue();
        }

        @Test
        @DisplayName("un punto no conforme no se marca: ya esta fuera, y el asterisco es para el que pasa por poco")
        void noConformeNoSeMarca() {
            // E = 0,6 > EMP = 0,5, y ademas |E| + U > EMP: sin el requisito de conforme se marcaria.
            PointResult punto = GumCalculator.point(d("10"), List.of(d("10.6")), d("0.5"), d("0.1"), false, d("0.1"));

            assertThat(punto.conforme()).isFalse();
            assertThat(punto.marcado()).isFalse();
            assertThat(GumCalculator.printed(punto).marcado()).isFalse();
        }

        @Test
        @DisplayName("un punto con holgura no se marca")
        void sinMarca() {
            PointResult punto = GumCalculator.point(d("10"), List.of(d("10.0")), d("0.5"), d("0.1"), false, d("0.01"));

            assertThat(punto.conforme()).isTrue();
            assertThat(punto.marcado()).isFalse();
        }
    }

    @Nested
    @DisplayName("El redondeo de lo que se imprime")
    class Redondeo {

        @Test
        @DisplayName("la U va a dos cifras significativas y hacia arriba: 0,3055 se imprime 0,31 y 2,0913 se imprime 2,1")
        void uHaciaArriba() {
            PointResult temperatura = GumCalculator.point(
                    d("19.4"), repetido("19.4", 10), d("0.5"), d("0.1"), false, GumCalculator.uStandard(d("0.30"), d("2")));
            PointResult humedad = GumCalculator.point(
                    d("53"), repetido("53", 10), d("3"), d("1"), false, GumCalculator.uStandard(d("2.01"), d("2")));

            assertThat(GumCalculator.printed(temperatura).uExpandida()).isEqualByComparingTo("0.31");
            assertThat(GumCalculator.printed(humedad).uExpandida()).isEqualByComparingTo("2.1");
        }

        @Test
        @DisplayName("una U que ya cabe en dos cifras no sube: nunca se redondea hacia arriba lo que no hace falta")
        void uExacta() {
            assertThat(GumCalculator.redondearArriba(d("0.25"), 2)).isEqualByComparingTo("0.25");
            assertThat(GumCalculator.redondearArriba(d("0.2501"), 2)).isEqualByComparingTo("0.26");
        }

        @Test
        @DisplayName("la media y el error se imprimen al ultimo decimal de la U")
        void mediaYErrorAlDecimalDeLaU() {
            List<BigDecimal> lecturas = List.of(d("20.5"), d("20.5"), d("20.4"));
            PointResult punto = GumCalculator.point(d("20.5"), lecturas, d("0.5"), d("0.1"), false, d("0.15"));
            PrintedPoint impreso = GumCalculator.printed(punto);

            // U ~ 0,36: dos decimales.
            assertThat(impreso.uExpandida().scale()).isEqualTo(2);
            assertThat(impreso.media().scale()).isEqualTo(2);
            assertThat(impreso.error().scale()).isEqualTo(2);
            assertThat(impreso.media()).isEqualByComparingTo("20.47");
            assertThat(impreso.error()).isEqualByComparingTo("-0.03");
        }

        @Test
        @DisplayName("una U de 100 o mas se imprime sin exponente: 123,4 se imprime 130 y no 1,3E+2")
        void uGrandeSinExponente() {
            PointResult punto = GumCalculator.point(d("1000"), repetido("1000", 5), d("500"), d("1"), false, d("60"));

            PrintedPoint impreso = GumCalculator.printed(punto);

            assertThat(impreso.uExpandida()).isEqualByComparingTo("130");
            assertThat(impreso.uExpandida().scale()).isGreaterThanOrEqualTo(0);
            assertThat(impreso.uExpandida().toString()).doesNotContain("E");
            assertThat(impreso.media().toString()).doesNotContain("E");
        }

        @Test
        @DisplayName("una desviacion de 100 o mas tampoco lleva exponente")
        void desviacionGrandeSinExponente() {
            PointResult punto = GumCalculator.point(
                    d("1000"), List.of(d("0"), d("1234"), d("2468")), d("5000"), d("1"), false, d("1"));

            assertThat(GumCalculator.printed(punto).desviacion().toString()).doesNotContain("E");
        }

        @Test
        @DisplayName("redondear lo impreso no cambia la conformidad que se decidio con lo sin redondear")
        void laConformidadNoSeRedondea() {
            PointResult punto = GumCalculator.point(d("10"), List.of(d("10.504")), d("0.5"), d("1"), false, d("0.01"));

            assertThat(punto.conforme()).isFalse();
            assertThat(GumCalculator.printed(punto).conforme()).isFalse();
        }
    }

    @Nested
    @DisplayName("Los datos invalidos")
    class Invalidos {

        @Test
        @DisplayName("sin lecturas, con una lectura nula, sin EMP o sin resolucion positivos, no se calcula")
        void rechaza() {
            assertThatThrownBy(() -> GumCalculator.point(d("1"), List.of(), d("1"), d("0.1"), false, d("0")))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> GumCalculator.point(
                            d("1"), java.util.Arrays.asList(d("1"), null), d("1"), d("0.1"), false, d("0")))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> GumCalculator.point(d("1"), List.of(d("1")), d("0"), d("0.1"), false, d("0")))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> GumCalculator.point(d("1"), List.of(d("1")), d("1"), d("0"), false, d("0")))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> GumCalculator.point(d("1"), List.of(d("1")), d("1"), d("0.1"), false, d("-1")))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
