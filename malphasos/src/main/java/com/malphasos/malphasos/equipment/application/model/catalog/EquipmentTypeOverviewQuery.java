package com.malphasos.malphasos.equipment.application.model.catalog;

/**
 * Lo que se le pide al listado de tipos de equipo: qué buscar, en qué sentido y qué página (2026-12-04).
 *
 * <p>La página empieza en cero y su tamaño se acota a [1, 100], como en los demás listados.
 *
 * @param texto       cada palabra tiene que estar en el nombre, la tecnología o el nombre de alguna magnitud
 *                    que se le verifica, sin distinguir mayúsculas ni tildes; nulo no filtra
 * @param descendente de la Z a la A; si no, de la A a la Z
 * @param tecnologia  solo los de esa tecnología predominante; nulo no filtra (2026-12-06)
 * @param conVerificacion solo los que tienen —true— o no tienen —false— alguna verificación vigente; nulo no
 *                    filtra (2026-12-06)
 * @param conProtocolo solo los que tienen o no tienen algún paso de protocolo vigente; nulo no filtra
 * @param retirados   true, solo los retirados; false, solo los activos; nulo, los dos (2026-12-06)
 */
public record EquipmentTypeOverviewQuery(
        String texto,
        boolean descendente,
        String tecnologia,
        Boolean conVerificacion,
        Boolean conProtocolo,
        Boolean retirados,
        int pagina,
        int tamano) {

    public static final int TAMANO_POR_DEFECTO = 15;
    public static final int TAMANO_MAXIMO = 100;

    public EquipmentTypeOverviewQuery {
        texto = texto == null || texto.isBlank() ? null : texto.strip();
        tecnologia = tecnologia == null || tecnologia.isBlank() ? null : tecnologia.strip();
        pagina = Math.max(pagina, 0);
        tamano = Math.clamp(tamano, 1, TAMANO_MAXIMO);
    }

    /** Sin filtros: la búsqueda de antes del 2026-12-06. */
    public EquipmentTypeOverviewQuery(String texto, boolean descendente, int pagina, int tamano) {
        this(texto, descendente, null, null, null, null, pagina, tamano);
    }
}
