package com.malphasos.malphasos.report.domain.serviceReport;

import com.malphasos.malphasos.client.domain.client.DocumentContacts;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationResults;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Lo que el informe imprime y no es del reporte: la orden, el cliente, el equipo, cómo se verifica, la
 * empresa y quién hizo el servicio (2026-10-17).
 *
 * <p>Decidido por el usuario con el diseño único del informe: <b>el informe se congela al cerrar</b>.
 * Mientras el reporte es borrador esto se compone en vivo cada vez que se pide; al cerrarse se copia y
 * se guarda con él, y desde ahí corregir el equipo, el cliente o la empresa no cambia un informe ya
 * entregado. Es la misma decisión que con los pasos del protocolo, la unidad de cada lectura y la ficha
 * de cada patrón, llevada a todo lo demás que se imprime.
 *
 * <p>El logo no viaja aquí: se guarda una vez por versión distinta, y el documento lleva su huella.
 *
 * <p><b>Desde la versión 2 ({@code V51}, 2026-10-28) lleva también lo que el reporte copiaba en sus filas</b>:
 * el texto y la posición de cada paso del protocolo, la tolerancia de cada verificación y la ficha de cada
 * patrón. Decidido por el usuario con el análisis del esquema: <b>una sola fuente para cada momento</b>.
 * Mientras el reporte es borrador todo se lee en vivo del catálogo, y al cerrarse, de aquí. Las filas del
 * reporte se quedan con lo que es suyo: qué paso se marcó, qué se midió, qué patrón se eligió. {@code V51}
 * llevó a esta versión los documentos que ya existían, leyendo las copias antes de quitarlas.
 *
 * @param version la forma de este documento, por si un día cambia lo que se copia
 * @param pasos los pasos del protocolo del reporte, en su orden
 * @param patrones los patrones elegidos en cada verificación, con su ficha
 * @param empresa nula si al componerlo no había empresa configurada: el informe sale sin membrete
 * @param ingeniero el nombre completo del ingeniero de la orden; nulo si la orden no tenía
 * @param calibracion la plantilla de calibración del tipo del equipo tal como estaba el día del cierre, desde la
 *     versión 3 (lote 2 de calibración, 2026-12-10); nula en un reporte que no es de calibración y en los
 *     documentos de las versiones 1 y 2. Lo medido —lecturas, resolución, patrones copiados— no va aquí: está
 *     en el contenido del reporte
 * @param huellaFirmaIngeniero la firma que el ingeniero tenía guardada (V38), por su huella; nula si no
 *     tenía ninguna, y entonces la línea se firma a mano
 * @param resultadosCalibracion lo que la calibración calculó el día del cierre, desde la versión 4 (2026-12-11,
 *     decidido por el usuario: «congelar al cerrar»): un informe cerrado no vuelve a calcular nada, y un cambio del
 *     cálculo no cambia uno ya firmado. Nulo en un reporte que no es de calibración, en un borrador —que se compone
 *     en vivo y se calcula— y en los documentos de las versiones 1 a 3; uno de la 3 con calibración se recalcula
 */
public record ReportDocument(
        int version,
        Orden orden,
        Cliente cliente,
        Equipo equipo,
        List<Verificacion> verificaciones,
        Empresa empresa,
        String ingeniero,
        String huellaFirmaIngeniero,
        List<Paso> pasos,
        List<Patron> patrones,
        CalibrationSnapshot calibracion,
        CalibrationResults resultadosCalibracion) {

    /**
     * La versión que se escribe. La 4 lleva los resultados congelados de una calibración y el rango del modelo, y
     * desde V73 (2026-12-11) también la aclaración del informe de calibración de la empresa, sin subir de versión: es
     * un campo más que un documento anterior no trae y se lee nulo, y el informe técnico no lo imprime. Lo mismo con
     * la familia de la calibración ({@code calibracion.familia}, lote B, 2026-12-15): un documento de la versión 3 o
     * de la 4 congelado antes no la trae, la lee nula y se imprime con el diseño genérico.
     */
    public static final int VERSION = 4;

    /** Sin resultados congelados: un borrador, o un documento de la versión 3. */
    public ReportDocument(
            int version,
            Orden orden,
            Cliente cliente,
            Equipo equipo,
            List<Verificacion> verificaciones,
            Empresa empresa,
            String ingeniero,
            String huellaFirmaIngeniero,
            List<Paso> pasos,
            List<Patron> patrones,
            CalibrationSnapshot calibracion) {
        this(version, orden, cliente, equipo, verificaciones, empresa, ingeniero, huellaFirmaIngeniero, pasos,
                patrones, calibracion, null);
    }

    /** Sin calibración: la forma de las versiones 1 y 2, y la de todo reporte que no es de calibración. */
    public ReportDocument(
            int version,
            Orden orden,
            Cliente cliente,
            Equipo equipo,
            List<Verificacion> verificaciones,
            Empresa empresa,
            String ingeniero,
            String huellaFirmaIngeniero,
            List<Paso> pasos,
            List<Patron> patrones) {
        this(version, orden, cliente, equipo, verificaciones, empresa, ingeniero, huellaFirmaIngeniero, pasos,
                patrones, null, null);
    }

    public ReportDocument {
        Objects.requireNonNull(orden, "El documento de un informe lleva su orden");
        Objects.requireNonNull(cliente, "El documento de un informe lleva su cliente");
        Objects.requireNonNull(equipo, "El documento de un informe lleva su equipo");
        verificaciones = verificaciones == null ? List.of() : List.copyOf(verificaciones);
        pasos = copia(pasos);
        patrones = copia(patrones);
        if (resultadosCalibracion != null && calibracion == null) {
            throw new IllegalArgumentException("Los resultados de una calibración se leen con su plantilla: un"
                    + " documento sin la plantilla congelada no lleva resultados");
        }
    }

    /**
     * El mismo documento con los resultados de la calibración congelados: lo que hace el cierre (versión 4). Recibe
     * un argumento, así que Jackson no lo toma por una propiedad y no se escribe en {@code t_documento}: lo que se
     * guarda son los componentes del registro.
     */
    public ReportDocument conResultadosCalibracion(CalibrationResults resultados) {
        return new ReportDocument(version, orden, cliente, equipo, verificaciones, empresa, ingeniero,
                huellaFirmaIngeniero, pasos, patrones, calibracion, resultados);
    }

    /**
     * El mismo documento con otras fichas de sus patrones de verificación, y todo lo demás igual: la carga de datos
     * pone a cada patrón el certificado que estaba vigente el día del servicio (2026-11-07). Una copia componente a
     * componente, para que quien cambia una parte no pierda en silencio las que no nombra. Recibe un argumento, así
     * que tampoco es una propiedad para Jackson.
     */
    public ReportDocument conPatrones(List<Patron> otros) {
        return new ReportDocument(version, orden, cliente, equipo, verificaciones, empresa, ingeniero,
                huellaFirmaIngeniero, pasos, otros, calibracion, resultadosCalibracion);
    }

    /**
     * El mismo documento con otro bloque del cliente, y todo lo demás igual: un informe cerrado se pinta y se imprime
     * con los contactos de hoy de su cliente (V76), sin reescribir lo que congeló. Una copia componente a componente,
     * como {@link #conPatrones}, y tampoco una propiedad para Jackson.
     */
    public ReportDocument conCliente(Cliente otro) {
        return new ReportDocument(version, orden, otro, equipo, verificaciones, empresa, ingeniero,
                huellaFirmaIngeniero, pasos, patrones, calibracion, resultadosCalibracion);
    }

    /** La ficha de un patrón elegido en una verificación, por los dos identificadores. Vacía si no está. */
    public java.util.Optional<UsedReferenceStandard> patron(UUID idVerificacion, UUID idEquipoPatron) {
        return patrones.stream()
                .filter(p -> p.idVerificacion().equals(idVerificacion) && p.ficha().id().equals(idEquipoPatron))
                .map(Patron::ficha)
                .findFirst();
    }

    /** Un paso por el protocolo del que salió. Vacío si no está. */
    public java.util.Optional<Paso> paso(UUID idProtocolo) {
        return pasos.stream().filter(paso -> paso.idProtocolo().equals(idProtocolo)).findFirst();
    }

    /** Una verificación por su identificador. Vacía si no está. */
    public java.util.Optional<Verificacion> verificacion(UUID idVerificacion) {
        return verificaciones.stream().filter(v -> v.id().equals(idVerificacion)).findFirst();
    }

    /** De la orden: el tipo de servicio y la garantía marcan las casillas; la periodicidad da el próximo. */
    public record Orden(
            String numero, String tipoServicio, boolean garantia, String periodicidad, LocalDate fechaProgramada) {
    }

    /** De quién es el equipo y dónde está, con quién responde por él. */
    public record Cliente(
            String nombre,
            String documento,
            String sede,
            String direccionSede,
            String ciudadSede,
            String area,
            List<String> responsables,
            List<String> telefonos,
            List<String> correos) {

        public Cliente {
            responsables = copia(responsables);
            telefonos = copia(telefonos);
            // Todos, sin recortar: lo que se congeló se guarda entero (V72). El constructor corre también al leer
            // el documento de la base, y el mapper lo vuelve a escribir en cada guardado; recortar aquí
            // reescribiría en silencio los informes cerrados.
            correos = copia(correos);
        }

        /**
         * Los correos que se muestran: los dos primeros de {@link #correos()} (2026-12-11). En un informe cerrado
         * antes de V72 son los dos primeros de lo que congeló, sin reescribir el documento; en uno cerrado
         * después la lista ya trae solo esos dos. No empieza por {@code get}: no es parte del documento, y así
         * no se guarda con él.
         */
        public List<String> correosVisibles() {
            return DocumentContacts.primeros(correos);
        }

        /**
         * Los teléfonos que se muestran: como mucho dos, gemelo de {@link #correosVisibles()} (V76). Un informe cerrado
         * se imprime con los de hoy de su cliente, que ya son dos como mucho; esto cuida el caso en que el cliente no
         * aparece y se imprime lo congelado, que antes de V76 eran todos los vigentes. El documento sigue guardando
         * todos, y no empieza por {@code get}: no es parte del documento.
         */
        public List<String> telefonosVisibles() {
            return DocumentContacts.primeros(telefonos);
        }

        /**
         * El mismo bloque con otros teléfonos y correos, y todo lo demás igual (V76): un informe cerrado se imprime
         * con los contactos que su cliente tiene escogidos hoy, decidido por el usuario el 2026-12-17. Lo usa quien
         * lo va a pintar o imprimir, sobre una copia: el documento guardado no se reescribe. Recibe argumentos, así
         * que Jackson no lo toma por una propiedad.
         */
        public Cliente conContactos(List<String> otrosTelefonos, List<String> otrosCorreos) {
            return new Cliente(nombre, documento, sede, direccionSede, ciudadSede, area, responsables,
                    otrosTelefonos, otrosCorreos);
        }
    }

    /**
     * Qué equipo es, con lo que su modelo y su tipo dicen de él.
     *
     * @param rango en qué rango mide, de la ficha técnica del modelo (V67): «0 a 200 kg». Desde la versión 4, porque lo
     *     imprime el informe de calibración; nulo si el modelo no lo dice y en los documentos anteriores
     */
    public record Equipo(
            String tipo,
            String marca,
            String modelo,
            String serie,
            String numeroHojaVida,
            String numeroInventario,
            String codigoInterno,
            String tecnologia,
            String uso,
            String riesgo,
            String alimentacion,
            BigDecimal voltaje,
            Integer potencia,
            BigDecimal amperaje,
            Integer frecuencia,
            String rango) {

        /** Sin rango: la forma de las versiones 1 a 3. */
        public Equipo(
                String tipo,
                String marca,
                String modelo,
                String serie,
                String numeroHojaVida,
                String numeroInventario,
                String codigoInterno,
                String tecnologia,
                String uso,
                String riesgo,
                String alimentacion,
                BigDecimal voltaje,
                Integer potencia,
                BigDecimal amperaje,
                Integer frecuencia) {
            this(tipo, marca, modelo, serie, numeroHojaVida, numeroInventario, codigoInterno, tecnologia, uso, riesgo,
                    alimentacion, voltaje, potencia, amperaje, frecuencia, null);
        }
    }

    /**
     * Cómo se verificaba el tipo del equipo: el nombre de la magnitud, su unidad, su tolerancia y sus puntos,
     * en orden.
     *
     * @param cantidadDatos <b>heredado</b>: las lecturas por punto que la verificación declaraba. Solo lo traen
     *     los documentos congelados antes de {@code V74} (2026-12-14), que lo escribían —1 o 2, nulo por
     *     tomas—, y la hoja impresa lo usa para imprimirlos exactamente como se firmaron, con la «· 2» de la
     *     segunda lectura de un punto. Desde {@code V74} en cada punto se toma una lectura y los documentos
     *     nuevos lo escriben nulo. Se queda para leer los de antes sin subir la versión del documento:
     *     decidido el 2026-12-14, y corregir esos reportes es un arreglo de datos aparte
     * @param tolerancia la que decide si una lectura es conforme, desde la versión 2; nula si la
     *     verificación no tenía
     * @param puntos en los documentos de antes de {@code V74}, en el orden en que salían de la base, que no
     *     significaba nada: la hoja los ordena por valor. En los nuevos, en el orden que el catálogo declara,
     *     con los valores repetidos que tenga, y la hoja sigue ese orden
     */
    public record Verificacion(
            UUID id, String magnitud, String unidad, Integer cantidadDatos, BigDecimal tolerancia, List<Punto> puntos) {

        public Verificacion {
            puntos = copia(puntos);
        }
    }

    /**
     * Un paso del protocolo: de qué protocolo salió, en qué posición iba y qué decía (versión 2).
     *
     * @param orden la prioridad del protocolo en el tipo del equipo; nula en uno que el tipo ya no tiene
     *     asignado, que va al final
     */
    public record Paso(UUID idProtocolo, Integer orden, String nombre, String descripcion, String indicacion) {
    }

    /** Un patrón elegido en una verificación, con la ficha que tenía (versión 2). */
    public record Patron(UUID idVerificacion, UsedReferenceStandard ficha) {
    }

    public record Punto(UUID id, BigDecimal valor) {
    }

    /**
     * La empresa que presta el servicio, como estaba. El logo, por su huella.
     *
     * @param aclaracion la del informe técnico
     * @param aclaracionCalibracion la propia del informe de calibración (V73, 2026-12-11), que el informe técnico
     *     no imprime; nula si la empresa no tiene, y en los documentos congelados antes de V73, que no traen la
     *     clave y se leen con ella nula
     */
    public record Empresa(
            String nombre,
            String nit,
            String direccion,
            String ciudad,
            String movil,
            String garantia,
            String aclaracion,
            String codigoInforme,
            String huellaDelLogo,
            String aclaracionCalibracion) {
    }

    private static <T> List<T> copia(List<T> lista) {
        return lista == null ? List.of() : List.copyOf(lista);
    }
}
