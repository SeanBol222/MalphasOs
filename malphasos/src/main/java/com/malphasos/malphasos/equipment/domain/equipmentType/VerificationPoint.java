package com.malphasos.malphasos.equipment.domain.equipmentType;

import com.malphasos.malphasos.shared.domain.numeric.SaneDecimal;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Un valor en el que se mantiene constante el patrón o el equipo durante una verificación.
 *
 * <p>No es un agregado: no tiene vida fuera de la {@link TypeVerification} que lo declara, de modo que
 * se entra y se sale por {@link EquipmentType}. Una verificación se hace en varios puntos —a 50, a 100
 * y a 150 mmHg— y en cada uno se toma <b>una</b> lectura.
 *
 * <p><b>Tiene posición desde el 2026-12-14 ({@code V74}, decidido por el usuario)</b>, y dos puntos de la
 * misma verificación pueden tener el mismo valor. Un simulador de oximetría recorre 85, 95, 98 y 98 %SpO2
 * —y 80, 40, 80 y 140 lpm—: el valor no identifica al punto, y el orden en que se recorren no es el de
 * menor a mayor. Hasta ese día cada punto se tomaba {@code cantidadDatos} veces y un valor no se podía
 * repetir, así que el segundo 98 entró en la carga como «segunda lectura del punto 98». La posición la pone
 * la verificación al declararlos —1, 2, 3… en el orden de la lista— y el esquema la guarda única por
 * verificación.
 *
 * <p><b>Ya no lleva unidad, y es la corrección del 2026-10-03.</b> La tenía, y eso obligaba a teclear
 * «mmHg» tantas veces como puntos hubiera, con el agujero de que dos puntos hermanos podían
 * contradecirse —50 mmHg y 100 kPa en la misma verificación—. La unidad la declara ahora la
 * verificación una sola vez y el punto la hereda, así que la contradicción dejó de ser expresable.
 *
 * <p><b>El valor admite negativos a propósito.</b> Un congelador se verifica a −20 °C, y exigir un
 * valor positivo habría dejado fuera media cadena de frío.
 *
 * <p>Se retira en vez de borrarse, como todo aquí: reconfigurar cómo se verifica un tipo no debe hacer
 * desaparecer el punto con el que se hicieron los reportes anteriores.
 */
public record VerificationPoint(UUID id, int orden, BigDecimal valor, boolean estadoActivo) {

    /** Cuántos decimales guarda la columna. Más allá, dos puntos distintos serían el mismo en la base. */
    private static final int DECIMALES = 4;

    public VerificationPoint {
        if (valor == null) {
            throw new IllegalArgumentException("Un punto de verificacion necesita su valor");
        }
        if (orden < 1) {
            // El esquema lo exige tambien (CHK_punto_verificacion_orden): aqui para que el mensaje sea
            // este y no un conflicto de integridad.
            throw new IllegalArgumentException(
                    "La posicion de un punto de verificacion empieza en 1, y se recibio " + orden);
        }
    }

    /**
     * Un punto nuevo, activo, en esa posición. El valor se normaliza a la escala de la columna.
     *
     * <p>La posición definitiva la pone {@link TypeVerification#of}, que numera los puntos en el orden de
     * su lista: la que llega aquí es la que el llamante cree que tiene.
     */
    public static VerificationPoint of(int orden, BigDecimal valor) {
        return new VerificationPoint(UUID.randomUUID(), orden, normalizar(valor), true);
    }

    /** Un punto que vuelve de la base, con su posición y su estado tal como están guardados. */
    public static VerificationPoint rehydrate(UUID id, int orden, BigDecimal valor, boolean estadoActivo) {
        return new VerificationPoint(id, orden, normalizar(valor), estadoActivo);
    }

    /** El mismo punto, retirado. Conserva su posición: la de los reportes que se firmaron con él. */
    public VerificationPoint deactivated() {
        return new VerificationPoint(id, orden, valor, false);
    }

    /** El mismo punto, en otra posición. Solo lo usa la verificación al numerar lo que declara. */
    VerificationPoint enPosicion(int posicion) {
        return posicion == orden ? this : new VerificationPoint(id, posicion, valor, estadoActivo);
    }

    /**
     * Si este punto mide en el mismo valor que el otro.
     *
     * <p>Compara por valor <b>numérico</b> y no por texto: {@code 100} y {@code 100.0000} son el mismo
     * punto, y {@code equals} de {@code BigDecimal} diría que no.
     *
     * <p>Hasta el 2026-12-14 era lo que impedía declarar dos veces el mismo valor en una verificación.
     * Desde {@code V74} un valor puede repetirse y esto solo sirve para comparar dos declaraciones
     * ({@link TypeVerification#declaraLoMismoQue}) y para que la carga encuentre el punto de una lectura.
     *
     * <p>Ya no compara unidades: dos puntos que se comparan son siempre de la misma verificación, y la
     * unidad es de la verificación.
     */
    public boolean mideLoMismoQue(VerificationPoint otro) {
        return valor.compareTo(otro.valor) == 0;
    }

    private static BigDecimal normalizar(BigDecimal valor) {
        return valor == null ? null : SaneDecimal.require(valor, "un punto de verificación").setScale(DECIMALES, java.math.RoundingMode.HALF_UP);
    }
}
