package com.malphasos.malphasos.equipment.domain.calibrationTemplate;

import java.util.Optional;
import java.util.Set;

/**
 * La familia de una calibración (V75, decidido por el usuario el 2026-12-14): fija en el código, se elige al crear
 * la calibración y no cambia, porque decide con qué estructura nace y qué diseño de informe se imprime. Por ahora
 * dos. Los equipos que no son de ninguna no se calibran en el sistema: no hay familia «General».
 *
 * <p>Cada familia dice de qué magnitudes son las unidades de sus parámetros —por su código,
 * {@code magnitud.n_codigo_magnitud}—, si admite la prueba de posiciones y si su parámetro es uno fijo: en
 * {@code BALANZAS} el parámetro es siempre «Masa», y por eso una calibración de balanzas tiene exactamente uno.
 */
public enum CalibrationFamily {

    /** Balanzas, básculas y grameras. */
    BALANZAS("Balanzas, básculas y grameras", Set.of("masa"), true, "Masa"),

    /** Termohigrómetros y termómetros, también los infrarrojos. */
    TERMOMETRIA("Termohigrómetros y termómetros", Set.of("temperatura", "humedad_relativa"), false, null);

    private final String etiqueta;
    private final Set<String> magnitudes;
    private final boolean admitePosiciones;
    private final String parametroFijo;

    CalibrationFamily(String etiqueta, Set<String> magnitudes, boolean admitePosiciones, String parametroFijo) {
        this.etiqueta = etiqueta;
        this.magnitudes = magnitudes;
        this.admitePosiciones = admitePosiciones;
        this.parametroFijo = parametroFijo;
    }

    /** Como se llama en pantalla y en los mensajes de error, no el nombre de la constante. */
    public String etiqueta() {
        return etiqueta;
    }

    /** Los códigos de las magnitudes de las que pueden ser las unidades de sus parámetros. */
    public Set<String> magnitudes() {
        return magnitudes;
    }

    /** Si una unidad de esa magnitud cabe en un parámetro de esta familia. */
    public boolean admiteMagnitud(String codigoMagnitud) {
        return codigoMagnitud != null && magnitudes.contains(codigoMagnitud);
    }

    /** Si admite la prueba de posiciones: solo un plato tiene posiciones. */
    public boolean admitePosiciones() {
        return admitePosiciones;
    }

    /** El nombre del único parámetro de la familia, si lo tiene fijo: «Masa» en balanzas. */
    public Optional<String> parametroFijo() {
        return Optional.ofNullable(parametroFijo);
    }
}
