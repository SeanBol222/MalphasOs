package com.malphasos.malphasos.report.domain.serviceReport.calibration;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Un equipo patrón usado en un parámetro de calibración, <b>con su ficha, su incertidumbre y su factor k
 * copiados</b> el día que se eligió (D1, 2026-12-10).
 *
 * <p><b>Es una excepción deliberada a {@code V51}</b>, que dejó de copiar las fichas de los patrones en las
 * filas del reporte para leerlas del catálogo mientras es borrador. Aquí se copian porque la incertidumbre
 * es la de <b>un certificado</b> y el cálculo de las lecturas de hoy depende de ella: renovar el certificado
 * en el catálogo borra la {@code U} del patrón, y un reporte que se está llenando no puede quedarse sin el
 * dato con el que ya midió. Elegirlo otra vez refresca la copia.
 *
 * @param id el patrón en el catálogo, para poder llegar al de hoy
 * @param idUnidad la unidad de la incertidumbre copiada, que es la del parámetro de entonces: si la plantilla cambia
 *     la unidad del parámetro, esta copia queda en otra y no entra al presupuesto (hay que elegir el patrón otra vez)
 * @param desdeOrden si llegó de los patrones de la orden (V60) y no lo puso el ingeniero
 * @param copiado el día en que se tomó la copia
 * @param incertidumbre la {@code U} del certificado, en la unidad del parámetro
 * @param factorCobertura su {@code k}, al menos 1
 */
public record CalibrationStandardCopy(
        UUID id,
        UUID idUnidad,
        boolean desdeOrden,
        LocalDate copiado,
        String nombre,
        String marca,
        String serie,
        String certificado,
        LocalDate vencimiento,
        String modelo,
        String codigoInterno,
        String rango,
        String resolucion,
        LocalDate fechaCalibracion,
        String empresaCalibradora,
        BigDecimal incertidumbre,
        BigDecimal factorCobertura) {

    public CalibrationStandardCopy {
        if (idUnidad == null) {
            throw new IllegalArgumentException("La incertidumbre del patron se copia en la unidad del parametro: hay"
                    + " que decir cual es");
        }
        if (id == null || nombre == null || serie == null || certificado == null || vencimiento == null) {
            throw new IllegalArgumentException("Un patron de calibracion necesita su identificador, nombre, serie,"
                    + " certificado y vencimiento: es lo que el informe imprime");
        }
        if (incertidumbre == null || incertidumbre.signum() < 0) {
            throw new IllegalArgumentException("La incertidumbre del patron " + nombre + " no puede faltar ni ser negativa");
        }
        if (factorCobertura == null || factorCobertura.compareTo(BigDecimal.ONE) < 0) {
            throw new IllegalArgumentException("El factor de cobertura del patron " + nombre + " es al menos 1");
        }
    }

    /** Si su certificado valía ese día. El último día cuenta. */
    public boolean vigenteEl(LocalDate dia) {
        return !dia.isAfter(vencimiento);
    }

    /** {@code U/k}: lo que entra al presupuesto de incertidumbre. */
    public BigDecimal uTipica() {
        return GumCalculator.uStandard(incertidumbre, factorCobertura);
    }

    /** La misma, dicha como llegada de la orden. */
    public CalibrationStandardCopy desdeLaOrden() {
        return new CalibrationStandardCopy(id, idUnidad, true, copiado, nombre, marca, serie, certificado, vencimiento,
                modelo, codigoInterno, rango, resolucion, fechaCalibracion, empresaCalibradora, incertidumbre,
                factorCobertura);
    }

    /** La misma, dicha como puesta por el ingeniero. */
    public CalibrationStandardCopy puestaAMano() {
        return new CalibrationStandardCopy(id, idUnidad, false, copiado, nombre, marca, serie, certificado, vencimiento,
                modelo, codigoInterno, rango, resolucion, fechaCalibracion, empresaCalibradora, incertidumbre,
                factorCobertura);
    }

    /** Si dice lo mismo que otra, sin contar el día en que se copió ni de dónde vino. */
    public boolean diceLoMismoQue(CalibrationStandardCopy otra) {
        return id.equals(otra.id)
                && idUnidad.equals(otra.idUnidad)
                && nombre.equals(otra.nombre)
                && java.util.Objects.equals(marca, otra.marca)
                && serie.equals(otra.serie)
                && certificado.equals(otra.certificado)
                && vencimiento.equals(otra.vencimiento)
                && java.util.Objects.equals(modelo, otra.modelo)
                && java.util.Objects.equals(codigoInterno, otra.codigoInterno)
                && java.util.Objects.equals(rango, otra.rango)
                && java.util.Objects.equals(resolucion, otra.resolucion)
                && java.util.Objects.equals(fechaCalibracion, otra.fechaCalibracion)
                && java.util.Objects.equals(empresaCalibradora, otra.empresaCalibradora)
                && incertidumbre.compareTo(otra.incertidumbre) == 0
                && factorCobertura.compareTo(otra.factorCobertura) == 0;
    }
}
