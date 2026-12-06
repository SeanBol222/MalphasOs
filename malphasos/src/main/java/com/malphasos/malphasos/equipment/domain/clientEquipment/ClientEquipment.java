package com.malphasos.malphasos.equipment.domain.clientEquipment;

import com.malphasos.malphasos.equipment.domain.clientEquipment.events.ClientEquipmentDecommissionedEvent;
import com.malphasos.malphasos.equipment.domain.clientEquipment.events.ClientEquipmentPayload;
import com.malphasos.malphasos.equipment.domain.clientEquipment.events.ClientEquipmentRegisteredEvent;
import com.malphasos.malphasos.equipment.domain.clientEquipment.events.ClientEquipmentRelocatedEvent;
import com.malphasos.malphasos.equipment.domain.clientEquipment.events.ClientEquipmentUpdatedEvent;
import com.malphasos.malphasos.shared.domain.events.AggregateRoot;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * Unidad física que un cliente posee, situada en un área de servicio de una de sus sedes.
 *
 * <p>Es sobre estas unidades sobre las que se hace el mantenimiento preventivo: son el punto donde
 * el catálogo de equipos se encuentra con la organización del cliente.
 *
 * <p>El modelo no cambia —una unidad no se convierte en otra cosa—, salvo para corregir un error de quien la
 * registró mientras nada la cite (2026-12-05, {@link #correct}); el área sí cambia: los equipos se
 * mueven entre las áreas de una sede, y ese traslado es un hecho que interesa fuera, porque cambia
 * quién responde por el equipo.
 *
 * <p><b>Toda unidad tiene serie, aunque no la traiga</b> (2026-11-03): la que se registra sin ella recibe
 * una provisional, {@code P:} y los seis primeros caracteres de su identificador, como los números de
 * reportes y órdenes. La {@code P} dice que no es la de la placa, y por eso nadie puede escribir una serie
 * que empiece así. La serie no cambia, salvo la provisional: se reemplaza una vez por la real, cuando
 * alguien la lee.
 *
 * <p><b>Su código interno es su identificador corto</b> (2026-12-03, V64): los seis primeros caracteres
 * en mayúsculas, como el número de reportes y órdenes. Hasta entonces era un texto que escribía el
 * cliente; lo que había pasó a la placa de inventario. Único: lo garantiza el índice de V64, y quien
 * registra la unidad elige otro identificador si el prefijo está tomado.
 */
@Getter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class ClientEquipment extends AggregateRoot {

    /** Lo que empieza la serie que pone MalphasOS a una unidad registrada sin ella. */
    public static final String PREFIJO_SERIE_PROVISIONAL = "P:";

    @EqualsAndHashCode.Include
    private final UUID id;

    private String serie;

    private UUID idModelo;

    private UUID idAreaServicio;

    /** Numero de inventario que le da el cliente, opcional. */
    private String numeroInventario;

    private LocalDate fechaCompra;

    private Long valorCompra;

    /** Quien vendió esta máquina, en texto libre. Opcional; entró con {@code V16}. */
    private String proveedor;

    /**
     * «HV-CDN-7A3E91»: el número de su hoja de vida, la sigla del cliente y el UID de la unidad (V68; hasta
     * entonces un consecutivo por cliente, ver {@code V20}). Lo asigna la base al registrarlo y no cambia nunca;
     * por eso es nulo en una unidad que todavía no se ha guardado, y final.
     */
    private final String numeroHojaVida;

    private boolean estadoActivo;

    private ClientEquipment(
            UUID id,
            String serie,
            UUID idModelo,
            UUID idAreaServicio,
            String numeroInventario,
            LocalDate fechaCompra,
            Long valorCompra,
            String proveedor,
            String numeroHojaVida,
            boolean estadoActivo) {

        this.id = id;
        this.serie = serie;
        this.idModelo = idModelo;
        this.idAreaServicio = idAreaServicio;
        this.numeroInventario = numeroInventario;
        this.fechaCompra = fechaCompra;
        this.valorCompra = valorCompra;
        this.proveedor = proveedor;
        this.numeroHojaVida = numeroHojaVida;
        this.estadoActivo = estadoActivo;
    }

    public static ClientEquipment register(
            String serie,
            UUID idModelo,
            UUID idAreaServicio,
            String numeroInventario,
            LocalDate fechaCompra,
            Long valorCompra,
            String proveedor) {

        UUID id = UUID.randomUUID();
        ClientEquipment unidad = new ClientEquipment(
                id,
                serie == null || serie.isBlank() ? serieProvisional(id) : validarSerie(serie),
                exigir(idModelo, "modelo"),
                exigir(idAreaServicio, "area de servicio"),
                normalizar(numeroInventario),
                validarFecha(fechaCompra),
                validarValor(valorCompra),
                normalizar(proveedor),
                null,
                true);

        unidad.registerEvent(new ClientEquipmentRegisteredEvent(
                unidad.metadataFor(ClientEquipmentRegisteredEvent.TYPE), unidad.payload()));

        return unidad;
    }

    public static ClientEquipment rehydrate(
            UUID id,
            String serie,
            UUID idModelo,
            UUID idAreaServicio,
            String numeroInventario,
            LocalDate fechaCompra,
            Long valorCompra,
            String proveedor,
            String numeroHojaVida,
            boolean estadoActivo) {

        return new ClientEquipment(id, serie, idModelo, idAreaServicio, numeroInventario,
                fechaCompra, valorCompra, proveedor, numeroHojaVida, estadoActivo);
    }

    /** Traslada la unidad a otra área de servicio. */
    public void relocateTo(UUID idAreaServicio) {
        UUID destino = exigir(idAreaServicio, "area de servicio");

        if (destino.equals(this.idAreaServicio)) {
            return;
        }

        this.idAreaServicio = destino;
        registerEvent(new ClientEquipmentRelocatedEvent(
                metadataFor(ClientEquipmentRelocatedEvent.TYPE), payload()));
    }

    /** Corrige los datos de compra y el inventario. Un valor nulo deja el campo como está. */
    public void update(
            String numeroInventario,
            LocalDate fechaCompra,
            Long valorCompra,
            String proveedor) {
        update(numeroInventario, fechaCompra, valorCompra, proveedor, null);
    }

    /**
     * Corrige los datos de compra y el inventario, y pone la serie real a una unidad que tenía la
     * provisional. Un valor nulo o vacío deja el campo como está.
     *
     * <p>Una serie real no se cambia: identifica la máquina, y cambiarla sería decir que esta fila es otro
     * equipo. Repetir la que ya tiene no es cambiarla.
     */
    public void update(
            String numeroInventario,
            LocalDate fechaCompra,
            Long valorCompra,
            String proveedor,
            String serie) {
        boolean cambio = false;

        if (serie != null && !serie.isBlank() && !serie.trim().equals(this.serie)) {
            if (!isSerieProvisional()) {
                throw new IllegalArgumentException(
                        "La serie de una unidad no cambia: solo se reemplaza una provisional, y esta es " + this.serie);
            }
            this.serie = validarSerie(serie);
            cambio = true;
        }

        if (numeroInventario != null
                && !Objects.equals(normalizar(numeroInventario), this.numeroInventario)) {
            this.numeroInventario = normalizar(numeroInventario);
            cambio = true;
        }
        if (fechaCompra != null && !fechaCompra.equals(this.fechaCompra)) {
            this.fechaCompra = validarFecha(fechaCompra);
            cambio = true;
        }
        if (valorCompra != null && !valorCompra.equals(this.valorCompra)) {
            this.valorCompra = validarValor(valorCompra);
            cambio = true;
        }
        if (proveedor != null && !Objects.equals(normalizar(proveedor), this.proveedor)) {
            this.proveedor = normalizar(proveedor);
            cambio = true;
        }

        if (cambio) {
            registerEvent(new ClientEquipmentUpdatedEvent(
                    metadataFor(ClientEquipmentUpdatedEvent.TYPE), payload()));
        }
    }

    /**
     * Corrige el modelo y la serie con que se registró la unidad (2026-12-05, decidido por el usuario).
     *
     * <p>Solo vale mientras nada la cite —ningún reporte, ninguna foto, ninguna intervención externa, ni
     * retirada—, y eso no lo sabe el agregado: lo comprueba el servicio, que pregunta a los demás módulos.
     * Pasado eso, cambiar el modelo sería decir que los reportes ya entregados hablan de otra máquina: se da
     * de baja y se registra de nuevo.
     *
     * <p>Una serie vacía deja la provisional que la unidad tenga, o le pone una si tenía una real: es como se
     * corrige una serie inventada para un equipo que no la trae. Corregir a lo mismo no emite nada.
     */
    public void correct(UUID idModelo, String serie) {
        UUID modelo = exigir(idModelo, "modelo");
        String nueva = serie == null || serie.isBlank()
                ? (isSerieProvisional() ? this.serie : serieProvisional(id))
                : validarSerie(serie);

        if (modelo.equals(this.idModelo) && nueva.equals(this.serie)) {
            return;
        }

        this.idModelo = modelo;
        this.serie = nueva;
        registerEvent(new ClientEquipmentUpdatedEvent(
                metadataFor(ClientEquipmentUpdatedEvent.TYPE), payload()));
    }

    /** Da de baja la unidad sin borrarla. Darla de baja dos veces no emite dos eventos. */
    public void decommission() {
        if (!estadoActivo) {
            return;
        }

        this.estadoActivo = false;
        registerEvent(new ClientEquipmentDecommissionedEvent(
                metadataFor(ClientEquipmentDecommissionedEvent.TYPE), payload()));
    }

    @Override
    protected String aggregateType() {
        return "ClientEquipment";
    }

    @Override
    protected String aggregateId() {
        return id.toString();
    }

    public static final int LARGO_CODIGO = 6;

    /** El código interno: los seis primeros caracteres del identificador, en mayúsculas (V64). */
    public String getCodigoInterno() {
        return codigoDe(id);
    }

    public static String codigoDe(UUID id) {
        return id.toString().substring(0, LARGO_CODIGO).toUpperCase(java.util.Locale.ROOT);
    }

    /** Si la serie es la que puso MalphasOS porque la unidad se registró sin ella. */
    public boolean isSerieProvisional() {
        return serie != null && serie.startsWith(PREFIJO_SERIE_PROVISIONAL);
    }

    private ClientEquipmentPayload payload() {
        return new ClientEquipmentPayload(serie, idModelo, idAreaServicio);
    }

    /** Una serie escrita por alguien: no vacía, y sin la marca de las provisionales. */
    private static String validarSerie(String serie) {
        if (serie == null || serie.isBlank()) {
            throw new IllegalArgumentException("Una unidad necesita su numero de serie");
        }
        String limpia = serie.trim();
        if (limpia.regionMatches(true, 0, PREFIJO_SERIE_PROVISIONAL, 0, PREFIJO_SERIE_PROVISIONAL.length())) {
            throw new IllegalArgumentException("Una serie no puede empezar por «" + PREFIJO_SERIE_PROVISIONAL
                    + "»: es la marca de las provisionales, que pone MalphasOS a lo que se registra sin serie");
        }

        return limpia;
    }

    private static String serieProvisional(UUID id) {
        return PREFIJO_SERIE_PROVISIONAL + id.toString().substring(0, 6);
    }

    private static UUID exigir(UUID valor, String campo) {
        if (valor == null) {
            throw new IllegalArgumentException("Una unidad necesita su " + campo);
        }

        return valor;
    }

    private static String normalizar(String valor) {
        return valor == null || valor.isBlank() ? null : valor.trim();
    }

    /** Un equipo no se compró en el futuro. */
    private static LocalDate validarFecha(LocalDate fechaCompra) {
        if (fechaCompra != null && fechaCompra.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException(
                    "La fecha de compra no puede estar en el futuro: " + fechaCompra);
        }

        return fechaCompra;
    }

    private static Long validarValor(Long valorCompra) {
        if (valorCompra != null && valorCompra < 0) {
            throw new IllegalArgumentException(
                    "El valor de compra no puede ser negativo, y se recibio " + valorCompra);
        }

        return valorCompra;
    }
}
