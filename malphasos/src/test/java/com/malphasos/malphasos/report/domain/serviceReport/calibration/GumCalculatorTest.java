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

        @Test
        @DisplayName("con dos lecturas ya hay desviacion: 10,0 y 10,2 dan s = 0,1414 y s/raiz(2) = 0,1")
        void dosLecturas() {
            PointResult punto =
                    GumCalculator.point(d("10"), List.of(d("10.0"), d("10.2")), d("1"), d("0.1"), false, d("0.05"));

            assertThat(punto.desviacion()).isNotNull();
            assertThat(punto.desviacion()).isEqualByComparingTo(d("0.02").sqrt(GumCalculator.PRECISION));
            assertThat(punto.uRepetibilidad()).isEqualByComparingTo("0.1");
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
    @DisplayName("Lo impreso lleva sus ceros: la pantalla escribe el mismo texto que se firma (2026-12-11)")
    class ConSusCeros {

        /** U del patron 0,30 con k = 2 y resolucion 0,1: U = 0,31 en los tres casos de la revision. */
        private PrintedPoint impreso(List<BigDecimal> lecturas) {
            return GumCalculator.printed(GumCalculator.point(
                    d("20.5"), lecturas, d("0.5"), d("0.1"), false, GumCalculator.uStandard(d("0.30"), d("2"))));
        }

        /** Un resultado escrito a mano, para tener una U exacta que la cuenta de verdad no da nunca. */
        private static PointResult conU(String media, String error, String desviacion, String uExpandida) {
            return new PointResult(d(media), d(error), desviacion == null ? null : d(desviacion), 5, BigDecimal.ZERO,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, d(uExpandida), true, false);
        }

        @Test
        @DisplayName("diez lecturas de 20,5: s = 0 se imprime con los decimales de la U, 0.00, y no 0.0")
        void desviacionCeroConLosDecimalesDeLaU() {
            PrintedPoint impreso = impreso(repetido("20.5", 10));

            assertThat(impreso.uExpandida().toPlainString()).isEqualTo("0.31");
            assertThat(impreso.desviacion().toPlainString()).isEqualTo("0.00");
            assertThat(impreso.media().toPlainString()).isEqualTo("20.50");
            assertThat(impreso.error().toPlainString()).isEqualTo("0.00");
        }

        @Test
        @DisplayName("20,4 20,4 20,5 20,6 20,6: s exacta de 0,1 se imprime 0.10, con dos cifras")
        void desviacionExactaDeUnaCifra() {
            PrintedPoint impreso = impreso(List.of(d("20.4"), d("20.4"), d("20.5"), d("20.6"), d("20.6")));

            assertThat(impreso.desviacion().toPlainString()).isEqualTo("0.10");
            assertThat(impreso.uExpandida().toPlainString()).isEqualTo("0.32");
            assertThat(impreso.media().toPlainString()).isEqualTo("20.50");
        }

        @Test
        @DisplayName("20,48 20,5 20,52: s exacta de 0,02 se imprime 0.020")
        void desviacionExactaPequena() {
            PrintedPoint impreso = impreso(List.of(d("20.48"), d("20.5"), d("20.52")));

            assertThat(impreso.desviacion().toPlainString()).isEqualTo("0.020");
            assertThat(impreso.uExpandida().toPlainString()).isEqualTo("0.31");
        }

        @Test
        @DisplayName("10,125 10,125 9,875 9,875 10: s exacta de 0,125 se imprime 0.13, con la mitad hacia arriba como"
                + " Excel")
        void desviacionEnLaMitadSube() {
            PrintedPoint impreso = impreso(List.of(d("10.125"), d("10.125"), d("9.875"), d("9.875"), d("10")));

            assertThat(impreso.desviacion().toPlainString()).isEqualTo("0.13");
        }

        @Test
        @DisplayName("una U exacta de una cifra se completa: 0,3 se imprime 0.30, y la media y el error a dos decimales")
        void uExactaSeCompleta() {
            PrintedPoint impreso = GumCalculator.printed(conU("20.5", "0", "0.1", "0.3"));

            assertThat(impreso.uExpandida().toPlainString()).isEqualTo("0.30");
            assertThat(impreso.media().toPlainString()).isEqualTo("20.50");
            assertThat(impreso.error().toPlainString()).isEqualTo("0.00");
            assertThat(impreso.desviacion().toPlainString()).isEqualTo("0.10");
        }

        @Test
        @DisplayName("la U se completa a dos cifras sea cual sea su escala, y sin exponente")
        void uImpresa() {
            assertThat(GumCalculator.uImpresa(d("0.3")).toPlainString()).isEqualTo("0.30");
            assertThat(GumCalculator.uImpresa(d("2")).toPlainString()).isEqualTo("2.0");
            assertThat(GumCalculator.uImpresa(d("0.25")).toPlainString()).isEqualTo("0.25");
            assertThat(GumCalculator.uImpresa(d("0.2501")).toPlainString()).isEqualTo("0.26");
            assertThat(GumCalculator.uImpresa(d("1E+2")).toString()).isEqualTo("100");
            assertThat(GumCalculator.uImpresa(d("123.4")).toString()).isEqualTo("130");
        }

        @Test
        @DisplayName("la desviacion se completa a dos cifras, y la de cero toma los decimales que le digan")
        void desviacionImpresa() {
            assertThat(GumCalculator.desviacionImpresa(d("0.1"), 2).toPlainString()).isEqualTo("0.10");
            assertThat(GumCalculator.desviacionImpresa(d("0.02"), 2).toPlainString()).isEqualTo("0.020");
            assertThat(GumCalculator.desviacionImpresa(d("0.041633"), 2).toPlainString()).isEqualTo("0.042");
            assertThat(GumCalculator.desviacionImpresa(d("3"), 0).toPlainString()).isEqualTo("3.0");
            assertThat(GumCalculator.desviacionImpresa(d("0"), 2).toPlainString()).isEqualTo("0.00");
            assertThat(GumCalculator.desviacionImpresa(d("0.000"), 0).toPlainString()).isEqualTo("0");
            assertThat(GumCalculator.desviacionImpresa(d("0"), 3).toPlainString()).isEqualTo("0.000");
            assertThat(GumCalculator.desviacionImpresa(d("1234"), 0).toString()).isEqualTo("1200");
            assertThat(GumCalculator.desviacionImpresa(null, 2)).isNull();
        }

        @Test
        @DisplayName("un error que redondea a cero se imprime sin signo")
        void errorCeroSinSigno() {
            PrintedPoint impreso = GumCalculator.printed(conU("20.496", "-0.004", null, "0.31"));

            assertThat(impreso.error().toPlainString()).isEqualTo("0.00");
            assertThat(impreso.media().toPlainString()).isEqualTo("20.50");
            assertThat(impreso.desviacion()).isNull();
        }
    }

    @Nested
    @DisplayName("Los bordes de lo impreso: cifras que suben de orden, signos y escalas extremas (2026-12-11)")
    class BordesDeLoImpreso {

        /** Un resultado escrito a mano: aqui importa lo que se imprime, no la cuenta que lo produjo. */
        private static PointResult resultado(String media, String error, String desviacion, String uExpandida) {
            return new PointResult(d(media), d(error), desviacion == null ? null : d(desviacion), 5, BigDecimal.ZERO,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, d(uExpandida), true, false);
        }

        @Test
        @DisplayName("una U de 123,4 se imprime 130, y la media y el error van a decenas, la posicion de su ultima"
                + " cifra (GUM 7.2.6); la s guarda sus dos cifras (2026-12-11)")
        void uMayorQueCien() {
            PrintedPoint impreso = GumCalculator.printed(resultado("1234.4", "34.6", "12.34", "123.4"));

            assertThat(impreso.uExpandida().toPlainString()).isEqualTo("130");
            // Decia 1234 y 35, «al ultimo decimal de la U»: el usuario decidio el 2026-12-11 la posicion de la ultima
            // cifra, tambien a la izquierda de la coma.
            assertThat(impreso.media().toPlainString()).isEqualTo("1230");
            assertThat(impreso.error().toPlainString()).isEqualTo("30");
            assertThat(impreso.desviacion().toPlainString()).isEqualTo("12");
            assertThat(impreso.media().scale()).isZero();
            assertThat(impreso.error().scale()).isZero();
        }

        @Test
        @DisplayName("con U = 130, una media de 1234,5 se imprime 1230 y un error de 35,2, 40 (2026-12-11)")
        void mediaYErrorADecenas() {
            PrintedPoint impreso = GumCalculator.printed(resultado("1234.5", "35.2", null, "130"));

            assertThat(impreso.uExpandida().toPlainString()).isEqualTo("130");
            assertThat(impreso.media().toPlainString()).isEqualTo("1230");
            assertThat(impreso.error().toPlainString()).isEqualTo("40");
            // La mitad se aleja del cero tambien en las decenas: 1235 sube a 1240 y −25 baja a −30.
            assertThat(GumCalculator.printed(resultado("1235", "-25", null, "130")).media().toPlainString())
                    .isEqualTo("1240");
            assertThat(GumCalculator.printed(resultado("1235", "-25", null, "130")).error().toPlainString())
                    .isEqualTo("-30");
            // Un error que a decenas es cero sale sin signo.
            assertThat(GumCalculator.printed(resultado("1230", "-4.9", null, "130")).error().toPlainString())
                    .isEqualTo("0");
        }

        @Test
        @DisplayName("una U de 99,6 se imprime 100, con su ultima cifra en las decenas, y la media va a decenas: 1234,5"
                + " se imprime 1230 (2026-12-11)")
        void uQueSubeACienLlevaLaMediaADecenas() {
            PrintedPoint impreso = GumCalculator.printed(resultado("1234.5", "35.2", "0", "99.6"));

            assertThat(impreso.uExpandida().toPlainString()).isEqualTo("100");
            assertThat(impreso.media().toPlainString()).isEqualTo("1230");
            assertThat(impreso.error().toPlainString()).isEqualTo("40");
            // Una s de cero con una U sin decimales se imprime 0, sin decimales ni exponente.
            assertThat(impreso.desviacion().toPlainString()).isEqualTo("0");
            assertThat(impreso.desviacion().toString()).isEqualTo("0");
        }

        @Test
        @DisplayName("una U de 9,96 se imprime 10, con su ultima cifra en las unidades: la media va a unidades")
        void uQueSubeADiez() {
            PrintedPoint impreso = GumCalculator.printed(resultado("1234.5", "35.5", "0", "9.96"));

            assertThat(impreso.uExpandida().toPlainString()).isEqualTo("10");
            assertThat(impreso.media().toPlainString()).isEqualTo("1235");
            assertThat(impreso.error().toPlainString()).isEqualTo("36");
            assertThat(impreso.desviacion().toPlainString()).isEqualTo("0");
        }

        @Test
        @DisplayName("una s de 99,6 sube a 100 y se imprime 100, sin exponente; lo mismo 9,96 y 0,0996")
        void desviacionQueSubeDeOrden() {
            assertThat(GumCalculator.desviacionImpresa(d("99.6"), 0).toPlainString()).isEqualTo("100");
            assertThat(GumCalculator.desviacionImpresa(d("99.6"), 0).toString()).isEqualTo("100");
            assertThat(GumCalculator.desviacionImpresa(d("9.96"), 0).toPlainString()).isEqualTo("10");
            assertThat(GumCalculator.desviacionImpresa(d("0.0996"), 2).toPlainString()).isEqualTo("0.10");
            assertThat(GumCalculator.desviacionImpresa(d("0.995"), 2).toPlainString()).isEqualTo("1.0");
            // Media cifra por debajo no sube: HALF_UP, no hacia arriba.
            assertThat(GumCalculator.desviacionImpresa(d("0.0994"), 2).toPlainString()).isEqualTo("0.099");
        }

        @Test
        @DisplayName("una U que sube de orden al redondear hacia arriba: 99,01 se imprime 100, 9,901 se imprime 10 y"
                + " 0,9901 se imprime 1.0")
        void uQueSubeDeOrden() {
            assertThat(GumCalculator.uImpresa(d("99.01")).toString()).isEqualTo("100");
            assertThat(GumCalculator.uImpresa(d("9.901")).toPlainString()).isEqualTo("10");
            assertThat(GumCalculator.uImpresa(d("0.9901")).toPlainString()).isEqualTo("1.0");

            PrintedPoint impreso = GumCalculator.printed(resultado("500.46", "0.46", "40.04", "99.01"));
            assertThat(impreso.uExpandida().toPlainString()).isEqualTo("100");
            assertThat(impreso.media().toPlainString()).isEqualTo("500");
            assertThat(impreso.error().toPlainString()).isEqualTo("0");
            assertThat(impreso.desviacion().toPlainString()).isEqualTo("40");
        }

        @Test
        @DisplayName("un error negativo conserva su signo y sus ceros: -0,126 se imprime -0.13 y -1,5 se imprime -1.50")
        void errorNegativo() {
            assertThat(GumCalculator.printed(resultado("20.374", "-0.126", null, "0.31")).error().toPlainString())
                    .isEqualTo("-0.13");
            assertThat(GumCalculator.printed(resultado("19", "-1.5", null, "0.31")).error().toPlainString())
                    .isEqualTo("-1.50");
            assertThat(GumCalculator.printed(resultado("19", "-1.5", null, "0.31")).media().toPlainString())
                    .isEqualTo("19.00");
        }

        @Test
        @DisplayName("un error de exactamente -0,005 con U = 0,31 se imprime -0.01: la media y el error redondean la"
                + " mitad alejandose del cero, como Excel (2026-12-11)")
        void errorEnElBordeDelMedioCentesimo() {
            // Decia 0.00, -0.02 y 0.00 en el primero, el cuarto y el ultimo: redondeaban al par (HALF_EVEN) hasta que el
            // usuario decidio el 2026-12-11 redondear como Excel.
            assertThat(GumCalculator.printed(resultado("20.495", "-0.005", null, "0.31")).error().toPlainString())
                    .isEqualTo("-0.01");
            assertThat(GumCalculator.printed(resultado("20.495", "-0.0050001", null, "0.31")).error().toPlainString())
                    .isEqualTo("-0.01");
            assertThat(GumCalculator.printed(resultado("20.495", "-0.0049999", null, "0.31")).error().toPlainString())
                    .isEqualTo("0.00");
            assertThat(GumCalculator.printed(resultado("20.495", "-0.015", null, "0.31")).error().toPlainString())
                    .isEqualTo("-0.02");
            assertThat(GumCalculator.printed(resultado("20.495", "-0.025", null, "0.31")).error().toPlainString())
                    .isEqualTo("-0.03");
            assertThat(GumCalculator.printed(resultado("20.505", "0.005", null, "0.31")).error().toPlainString())
                    .isEqualTo("0.01");
        }

        @Test
        @DisplayName("una media de 20,485 con U = 0,31 se imprime 20.49, y 20,475, 20.48: la mitad sube, no va al par"
                + " (2026-12-11)")
        void mediaEnElBordeDelMedioCentesimo() {
            assertThat(GumCalculator.printed(resultado("20.485", "-0.015", null, "0.31")).media().toPlainString())
                    .isEqualTo("20.49");
            assertThat(GumCalculator.printed(resultado("20.475", "-0.025", null, "0.31")).media().toPlainString())
                    .isEqualTo("20.48");
            assertThat(GumCalculator.printed(resultado("-20.485", "0", null, "0.31")).media().toPlainString())
                    .isEqualTo("-20.49");
        }

        @Test
        @DisplayName("una U diminuta se imprime con todos sus ceros y sin exponente: 0.00000058, y el error cero como"
                + " 0.00000000, no 0E-8")
        void uDiminuta() {
            PrintedPoint impreso = GumCalculator.printed(resultado("100", "0", "0", "0.000000577"));

            assertThat(impreso.uExpandida().toPlainString()).isEqualTo("0.00000058");
            assertThat(impreso.media().toPlainString()).isEqualTo("100.00000000");
            assertThat(impreso.error().toPlainString()).isEqualTo("0.00000000");
            assertThat(impreso.desviacion().toPlainString()).isEqualTo("0.00000000");
            // Por esto la respuesta usa toPlainString(): toString() de estos mismos valores lleva exponente.
            assertThat(impreso.uExpandida().toString()).isEqualTo("5.8E-7");
            assertThat(impreso.error().toString()).isEqualTo("0E-8");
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

    /**
     * La repetibilidad de un punto libre con el patrón leído una vez (decidido por el usuario el 2026-12-16, que retira el
     * patrón en cada toma del 2026-12-15): {@code E = x̄ − p} contra esa única lectura y {@code s} de las del equipo, con
     * los mismos números, escala incluida, que daba la forma de una sola referencia.
     */
    @Nested
    @DisplayName("El patron leido una vez en la repetibilidad (2026-12-16)")
    class PatronUnaVez {

        @Test
        @DisplayName("el punto X1 de la maqueta Gen-TH-2: patron 19,4 y diez del equipo dan 20,48, +1,08, s 0,042 y"
                + " U 0,31")
        void elDeLaMaqueta() {
            List<BigDecimal> lecturas = List.of(d("20.5"), d("20.5"), d("20.5"), d("20.4"), d("20.5"), d("20.4"),
                    d("20.5"), d("20.5"), d("20.5"), d("20.5"));

            PointResult punto = GumCalculator.point(d("19.4"), lecturas, d("3"), d("0.1"), false,
                    GumCalculator.uStandard(d("0.3"), d("2")));
            PrintedPoint impreso = GumCalculator.printed(punto);

            assertThat(punto.error()).isEqualByComparingTo("1.08");
            assertThat(impreso.media().toPlainString()).isEqualTo("20.48");
            assertThat(impreso.error().toPlainString()).isEqualTo("1.08");
            assertThat(impreso.desviacion().toPlainString()).isEqualTo("0.042");
            assertThat(impreso.uExpandida().toPlainString()).isEqualTo("0.31");
            assertThat(punto.conforme()).isTrue();
        }

        @Test
        @DisplayName("diez lecturas iguales del equipo dan s = 0, y U no es cero")
        void diezIguales() {
            PointResult punto = GumCalculator.point(d("21.4"), repetido("22.5", 10), d("3"), d("0.1"), false,
                    GumCalculator.uStandard(d("0.3"), d("2")));

            assertThat(punto.desviacion()).isEqualByComparingTo("0");
            assertThat(punto.uRepetibilidad()).isEqualByComparingTo("0");
            assertThat(punto.uExpandida().signum()).isPositive();
            assertThat(GumCalculator.printed(punto).error().toPlainString()).isEqualTo("1.10");
            assertThat(GumCalculator.printed(punto).desviacion().toPlainString()).isEqualTo("0.00");
        }

        @Test
        @DisplayName("con un patron negativo el error lleva el signo de la diferencia: una nevera")
        void patronNegativo() {
            // x̄ = −54,3/3 = −18,1 y p = −18,4: E = +0,3.
            PointResult punto = GumCalculator.point(d("-18.4"), List.of(d("-18.1"), d("-18.2"), d("-18.0")), d("1"),
                    d("0.1"), false, d("0.15"));

            assertThat(punto.error()).isEqualByComparingTo("0.3");
            assertThat(punto.conforme()).isTrue();
        }

        @Test
        @DisplayName("una media que no termina da E = x̄ − p con la escala de siempre, no (Σx − n·p)/n")
        void conSuEscalaDeSiempre() {
            // x̄ = 61,4/3 = 20,466666666666666667 a 20 cifras, y x̄ − 20,5 = −0,033333333333333333, con escala 18; por
            // las diferencias saldría −0,1/3 = −0,033333333333333333333, con escala 21: otro número en un informe ya
            // calculado.
            List<BigDecimal> lecturas = List.of(d("20.5"), d("20.5"), d("20.4"));

            PointResult punto = GumCalculator.point(d("20.5"), lecturas, d("0.5"), d("0.1"), false, d("0.15"));

            assertThat(punto.error()).isEqualTo(d("-0.033333333333333333"));
            assertThat(punto.media()).isEqualTo(d("20.466666666666666667"));
        }
    }
}
