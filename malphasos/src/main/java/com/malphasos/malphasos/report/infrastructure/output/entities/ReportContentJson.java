package com.malphasos.malphasos.report.infrastructure.output.entities;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * La forma de {@code reporte_servicio.t_contenido} (V59): lo que el reporte dice, en un solo documento.
 *
 * <p>Es un modelo de persistencia y no del dominio, como las entidades de al lado: el agregado no sabe que
 * se guarda en JSON. Los nombres son los de la migración, clave por clave, porque los dos escriben el mismo
 * documento —V59 los de antes, el mapper los de ahora— y los dos los lee el mismo código.
 *
 * <p>Solo lo vigente: una lectura corregida o un accesorio quitado no se guardan (decidido por el usuario
 * con V59). Y nada del catálogo: el nombre de un paso, la unidad, la tolerancia, el valor nominal de un punto o
 * la ficha de un patrón se leen del catálogo en un borrador y de {@code t_documento} en un cerrado. La lectura
 * del patrón en un punto libre de calibración (V71) sí va aquí: no es del catálogo, la toma el ingeniero en cada
 * servicio.
 *
 * @param version la forma del documento; hoy {@value #VERSION}. La 2 añadió {@code calibracion}; una fila de la 1
 *     se lee igual, sin esa sección, y no se rellena: se escribe como 2 la próxima vez que se guarde. La lectura
 *     del patrón de un punto (V71) no cambió la versión: es una clave opcional, y un documento sin ella se lee
 *     igual. Tampoco la del patrón en cada toma (2026-12-15), {@code lecturasPatron}, que solo se escribe donde hay
 *     alguna
 * @param calibracion la sección de calibración (lote 2, 2026-12-10); nula en un reporte que no es de calibración
 */
public record ReportContentJson(
        int version,
        String falla,
        String diagnostico,
        String causa,
        String repuestos,
        String procedimientos,
        String observaciones,
        Ingreso ingreso,
        Recibe recibe,
        List<Paso> pasos,
        List<Accesorio> accesorios,
        List<Verificacion> verificaciones,
        Calibracion calibracion) {

    public static final int VERSION = 2;

    /** La primera forma del documento, que todavía se lee. */
    public static final int VERSION_MINIMA = 1;

    public ReportContentJson {
        pasos = pasos == null ? List.of() : List.copyOf(pasos);
        accesorios = accesorios == null ? List.of() : List.copyOf(accesorios);
        verificaciones = verificaciones == null ? List.of() : List.copyOf(verificaciones);
    }

    /** Las dos verificaciones al ingreso; cada una es nula mientras no se registra. */
    public record Ingreso(Estado fisico, Estado operativo) {
    }

    public record Estado(String estado, String observacion) {
    }

    /** Quien recibe sin ser persona registrada. Si lo es, va en {@code k_id_recibe} y esto es nulo. */
    public record Recibe(String nombre, String cedula, String cargo) {
    }

    /** Un paso del protocolo, por el protocolo del que salió: un reporte no repite protocolo. */
    public record Paso(UUID protocolo, String estado, String nota) {
    }

    /** Un accesorio; su orden es su posición en el arreglo. */
    public record Accesorio(String nombre, boolean conforme, String observacion) {
    }

    /** Una verificación del tipo del equipo, con los patrones que se usaron en ella y sus lecturas. */
    public record Verificacion(UUID id, List<Patron> patrones, List<Lectura> lecturas) {

        public Verificacion {
            patrones = patrones == null ? List.of() : List.copyOf(patrones);
            lecturas = lecturas == null ? List.of() : List.copyOf(lecturas);
        }
    }

    /**
     * Un patrón elegido en la verificación.
     *
     * @param desdeOrden si llegó de los patrones de la orden (V60); los de antes, todos falsos
     */
    public record Patron(UUID id, boolean desdeOrden) {
    }

    /**
     * Una lectura: dónde se tomó y lo que marcaron el patrón y el equipo.
     *
     * @param punto nulo en una verificación de modalidad variable, que no declara puntos
     */
    public record Lectura(UUID punto, int secuencia, BigDecimal patron, BigDecimal equipo) {
    }

    /**
     * La sección de calibración: las condiciones y, por parámetro de la plantilla, lo que el reporte dice. Los
     * arreglos van en un orden fijo —los identificadores como texto, las lecturas por número—. Nada calculado:
     * el error, la desviación, la incertidumbre y la conformidad se recomputan al pedirlos.
     */
    public record Calibracion(Condiciones condiciones, List<ParametroCalibracion> parametros) {

        public Calibracion {
            parametros = parametros == null ? List.of() : List.copyOf(parametros);
        }
    }

    public record Condiciones(
            BigDecimal temperaturaInicial,
            BigDecimal temperaturaFinal,
            BigDecimal humedadInicial,
            BigDecimal humedadFinal,
            BigDecimal presion) {
    }

    /** Un parámetro de la plantilla del tipo, con la unidad que tenía cuando se registró. */
    public record ParametroCalibracion(
            UUID id,
            UUID unidad,
            BigDecimal resolucion,
            List<PatronCalibracion> patrones,
            List<PuntoCalibracion> puntos) {

        public ParametroCalibracion {
            patrones = patrones == null ? List.of() : List.copyOf(patrones);
            puntos = puntos == null ? List.of() : List.copyOf(puntos);
        }
    }

    /**
     * Un patrón con su copia: el día de la copia, su ficha y su incertidumbre con el factor k de su certificado.
     * Es la excepción a V51 que decidió el lote 2: la incertidumbre se copia porque el cálculo depende de ella.
     */
    public record PatronCalibracion(
            UUID id,
            UUID unidad,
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
    }

    /**
     * Un punto de la plantilla con lo que se leyó.
     *
     * @param lecturaPatron lo que marcó el patrón en un punto libre de exactitud (V71); nula en un punto con nominal o
     *     posición, mientras no se anote, y en todo documento escrito antes de V71
     * @param lecturasPatron lo que marcó el patrón en cada toma de un punto libre de repetibilidad (2026-12-15). Clave
     *     opcional: se omite vacía, de modo que un punto sin ellas se escribe igual que antes, y un documento anterior
     *     se lee con la lista vacía
     */
    public record PuntoCalibracion(
            UUID id,
            BigDecimal lecturaPatron,
            List<LecturaCalibracion> lecturas,
            @JsonInclude(JsonInclude.Include.NON_EMPTY) List<LecturaCalibracion> lecturasPatron) {

        public PuntoCalibracion {
            lecturas = lecturas == null ? List.of() : List.copyOf(lecturas);
            lecturasPatron = lecturasPatron == null ? List.of() : List.copyOf(lecturasPatron);
        }
    }

    public record LecturaCalibracion(int secuencia, BigDecimal valor) {
    }
}
