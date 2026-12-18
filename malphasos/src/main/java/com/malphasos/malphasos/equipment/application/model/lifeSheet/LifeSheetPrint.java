package com.malphasos.malphasos.equipment.application.model.lifeSheet;

import java.util.List;
import java.util.UUID;

/**
 * La hoja de vida tal como se imprime (2026-10-18): cada dato ya escrito como sale en el papel —fechas,
 * etiquetas, rayas donde falta algo—, para que la plantilla solo lo coloque. La compone
 * {@code LifeSheetPrintComposer} con las mismas reglas que tenía la pantalla cuando la hoja se imprimía
 * desde el navegador.
 */
public record LifeSheetPrint(
        UUID idEquipoCliente,
        Empresa empresa,
        String numeroHojaVida,
        String nombreDelEquipo,
        String serie,
        String area,
        String cliente,
        boolean deBaja,
        Estado estado,
        Identificacion identificacion,
        Cliente datosDelCliente,
        String definicion,
        /** La foto del equipo como {@code data:} URI (V58), o nula: el recuadro sale vacío. */
        String foto,
        Compra compra,
        Caracteristicas caracteristicas,
        List<Paso> protocolo,
        List<String> cuidado,
        String limpiezaCotidiana,
        List<Linea> historial,
        String codigoYFecha) {

    /** El membrete. Sin empresa configurada, todo vacío: el documento sale sin él. */
    public record Empresa(String nombre, String logo, String direccion, String telefonos, String correo) {

        public static final Empresa NINGUNA = new Empresa("", null, "", "", "");
    }

    /**
     * La fila de estado: lo que se sabe del equipo en tres segundos. Desde el 2026-12-05 termina en el UUID
     * —el comienzo del identificador, que es su código interno desde V64— y no en el riesgo, que bajó a la
     * identificación (pedido por el usuario).
     */
    public record Estado(String actual, String ultimoServicio, int intervenciones, String uuid) {
    }

    /** Del equipo: el riesgo va al lado del registro INVIMA, y el área abajo, a todo el ancho (2026-12-05). */
    public record Identificacion(
            String tipo, String marcaYModelo, String serie, String placa, String invima, String riesgo,
            String area) {
    }

    /**
     * Sin responsable desde el 2026-12-17 (pedido por el usuario): la hoja impresa no nombra a quien responde por el
     * equipo en el cliente. La pantalla y el API lo conservan, y el historial sigue diciendo quién hizo cada servicio.
     */
    public record Cliente(
            String razonSocialYNit, String sedeYCiudad, String direccion, String telefonos, String correos) {
    }

    /**
     * Voltaje con corriente y potencia con frecuencia, de dos en dos, y el rango y la resolución del modelo (V67)
     * (2026-12-05, pedido por el usuario).
     */
    /**
     * Origen y compra del equipo, bajo la definición y uso (2026-12-06, pedido por el usuario): cada dato con su
     * etiqueta, en lugar de una línea corrida. El valor de compra no sale en la hoja impresa.
     */
    public record Compra(String fabricante, String paisDeOrigen, String proveedor, String fechaDeCompra) {
    }

    public record Caracteristicas(
            String tecnologia, String uso, String alimentacion, String voltajeYCorriente,
            String potenciaYFrecuencia, String rango, String resolucion, String especificas) {
    }

    /** Un paso del protocolo preventivo, en el orden de su prioridad. */
    public record Paso(String nombre, String descripcion, String indicacion) {
    }

    /**
     * Una intervención del historial.
     *
     * @param marca la clave del resultado, que decide la forma de su cuadrado
     * @param enRojo si el resultado no es «operativo»
     */
    public record Linea(
            String fecha, String servicio, String descripcion, String responsable, String marca, String resultado,
            boolean enRojo) {
    }
}
