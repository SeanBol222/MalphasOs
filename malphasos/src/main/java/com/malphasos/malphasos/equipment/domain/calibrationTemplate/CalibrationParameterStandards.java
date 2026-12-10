package com.malphasos.malphasos.equipment.domain.calibrationTemplate;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.events.CalibrationParameterStandardsAssignedEvent;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.events.CalibrationParameterStandardsAssignedPayload;
import com.malphasos.malphasos.shared.domain.events.AggregateRoot;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * Los equipos patrón con que se calibra un parámetro de la plantilla (V70, 2026-12-10), como los de cada
 * verificación (V60): dos tipos que miden masa no usan las mismas pesas, así que el catálogo dice cuáles
 * sirven para cada parámetro y no se ofrecen todos.
 *
 * <p>Es un agregado propio por lo mismo que {@code VerificationStandards}: cambia por motivos distintos que
 * la plantilla —se compra un patrón, se retira otro— y no la necesita para validarse. Su identidad es la del
 * parámetro: hay uno por parámetro, aunque esté vacío. Es un conjunto, sin orden ni borrado lógico.
 */
@Getter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class CalibrationParameterStandards extends AggregateRoot {

    @EqualsAndHashCode.Include
    private final UUID idParametro;

    private final Set<UUID> patrones = new HashSet<>();

    private CalibrationParameterStandards(UUID idParametro, Iterable<UUID> patrones) {
        if (idParametro == null) {
            throw new IllegalArgumentException("Los patrones de calibración son de un parámetro");
        }

        this.idParametro = idParametro;
        patrones.forEach(this.patrones::add);
    }

    /** Tope de tamaño: el catálogo de una empresa no se acerca, y sin él una petición puede pedir miles. */
    public static final int MAXIMO_DE_PATRONES = 100;

    /** Los de un parámetro que todavía no tiene ninguno. */
    public static CalibrationParameterStandards empty(UUID idParametro) {
        return new CalibrationParameterStandards(idParametro, List.of());
    }

    /** Leer de la base no es un hecho del dominio: no emite. */
    public static CalibrationParameterStandards rehydrate(UUID idParametro, Iterable<UUID> patrones) {
        return new CalibrationParameterStandards(idParametro, patrones);
    }

    /** Copia inmutable. */
    public Set<UUID> getPatrones() {
        return Set.copyOf(patrones);
    }

    /** Si este patrón sirve para este parámetro. */
    public boolean admite(UUID idPatron) {
        return patrones.contains(idPatron);
    }

    /**
     * Fija los patrones del parámetro. Una lista vacía los quita todos. Un patrón no se repite en la lista.
     * Si lo pedido es lo que ya había, no emite nada.
     */
    public void assign(List<UUID> pedidos) {
        if (pedidos == null) {
            throw new IllegalArgumentException("La lista de patrones puede estar vacía, pero no faltar");
        }
        if (pedidos.size() > MAXIMO_DE_PATRONES) {
            throw new IllegalArgumentException(
                    "Un parámetro de calibración admite como mucho " + MAXIMO_DE_PATRONES + " patrones");
        }

        Set<UUID> nuevos = new HashSet<>();

        for (UUID pedido : pedidos) {
            if (pedido == null) {
                throw new IllegalArgumentException("Cada patrón de la lista necesita su identificador");
            }
            if (!nuevos.add(pedido)) {
                throw new IllegalArgumentException("El patrón " + pedido + " está dos veces en la lista");
            }
        }

        if (nuevos.equals(patrones)) {
            return;
        }

        patrones.clear();
        patrones.addAll(nuevos);
        registerEvent(new CalibrationParameterStandardsAssignedEvent(
                metadataFor(CalibrationParameterStandardsAssignedEvent.TYPE),
                new CalibrationParameterStandardsAssignedPayload(idParametro, new ArrayList<>(pedidos))));
    }

    @Override
    protected String aggregateType() {
        return "CalibrationParameterStandards";
    }

    @Override
    protected String aggregateId() {
        return idParametro.toString();
    }
}
