package com.malphasos.malphasos.report.application.services.serviceReport.sheet;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * El plato de una balanza visto desde arriba, con cada posición de la prueba en su sitio (lote B, 2026-12-15, maqueta
 * {@code Gen-Balanza-2-Rep-A} aprobada por el usuario): lo que el informe de las balanzas dibuja en lugar de la
 * gráfica de la prueba de posiciones.
 *
 * <p>Cada posición se sitúa <b>por su nombre</b>, con la misma regla que la captura en pantalla
 * ({@code bloque-de-parametro.ts}, {@code lugar}): sin tildes ni mayúsculas, «adelante», «delante» o «frente» van abajo
 * —el frente del plato es el lado de quien lo mira— y «atrás» o «fondo» arriba; «izquierda» y «derecha» a su lado; lo
 * que no se dice, al medio; y sin ninguna de las dos cosas, solo «centro» se sitúa. Si alguna posición no se deja
 * situar no hay dibujo, y tampoco si dos caen en el mismo sitio: dos círculos montados no dicen nada. Esto último no
 * lo mira la captura, y es a propósito: allí el dibujo acompaña a quien escribe, aquí se firma.
 *
 * <p>Puro y sin estado: el lienzo mide 200 × 200, lo fija la plantilla, y cada marca lleva el número de su fila.
 */
public final class CalibrationPlate {

    /** Donde van las posiciones de un borde: a 36 del borde, para que el círculo de 16 de radio no lo toque. */
    static final double CERCA = 36;

    static final double MEDIO = 100;

    static final double LEJOS = 164;

    private static final Pattern DELANTE = Pattern.compile("adelante|delante|frente");
    private static final Pattern ATRAS = Pattern.compile("atras|fondo");
    private static final Pattern IZQUIERDA = Pattern.compile("izquierda");
    private static final Pattern DERECHA = Pattern.compile("derecha");
    private static final Pattern CENTRO = Pattern.compile("centro");
    private static final Pattern MARCAS = Pattern.compile("\\p{M}+");

    private CalibrationPlate() {
    }

    /**
     * El plato con esas posiciones, numeradas en su orden desde 1, o vacío si alguna no se sitúa, si dos caen en el
     * mismo sitio o si no hay ninguna.
     */
    public static Optional<CalibrationSheet.Plato> of(List<String> posiciones) {
        if (posiciones == null || posiciones.isEmpty()) {
            return Optional.empty();
        }

        List<CalibrationSheet.Plato.Marca> marcas = new ArrayList<>();
        Set<Sitio> ocupados = new HashSet<>();
        for (int i = 0; i < posiciones.size(); i++) {
            String nombre = posiciones.get(i);
            Optional<Sitio> sitio = sitio(nombre);
            if (sitio.isEmpty() || !ocupados.add(sitio.get())) {
                return Optional.empty();
            }
            marcas.add(new CalibrationSheet.Plato.Marca(i + 1, nombre, sitio.get().x(), sitio.get().y()));
        }

        return Optional.of(new CalibrationSheet.Plato(marcas, descripcion(marcas)));
    }

    /** Un sitio del plato, en unidades del lienzo: dos posiciones en el mismo son iguales. */
    record Sitio(double x, double y) {
    }

    /** Dónde va una posición por su nombre, o vacío si no se deja situar. */
    static Optional<Sitio> sitio(String nombre) {
        if (nombre == null) {
            return Optional.empty();
        }
        String texto = normalizar(nombre);
        Double y = DELANTE.matcher(texto).find() ? Double.valueOf(LEJOS)
                : ATRAS.matcher(texto).find() ? Double.valueOf(CERCA) : null;
        Double x = IZQUIERDA.matcher(texto).find() ? Double.valueOf(CERCA)
                : DERECHA.matcher(texto).find() ? Double.valueOf(LEJOS) : null;

        if (x == null && y == null) {
            return CENTRO.matcher(texto).find() ? Optional.of(new Sitio(MEDIO, MEDIO)) : Optional.empty();
        }

        return Optional.of(new Sitio(x == null ? MEDIO : x, y == null ? MEDIO : y));
    }

    /** Sin tildes ni mayúsculas, como {@code normalizar} del frontend. */
    static String normalizar(String texto) {
        return MARCAS.matcher(Normalizer.normalize(texto, Normalizer.Form.NFD)).replaceAll("")
                .toLowerCase(Locale.ROOT);
    }

    /**
     * Lo que el dibujo dice a quien no lo ve: «Plato de la balanza visto desde arriba, con 5 posiciones numeradas: 1,
     * centro; 2, adelante, izquierda; …».
     */
    private static String descripcion(List<CalibrationSheet.Plato.Marca> marcas) {
        List<String> partes = marcas.stream()
                .map(marca -> marca.numero() + ", " + CalibrationFormat.enFrase(marca.nombre()))
                .toList();

        return "Plato de la balanza visto desde arriba, con " + marcas.size()
                + (marcas.size() == 1 ? " posición numerada: " : " posiciones numeradas: ")
                + String.join("; ", partes);
    }
}
