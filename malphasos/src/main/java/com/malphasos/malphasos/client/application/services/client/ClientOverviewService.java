package com.malphasos.malphasos.client.application.services.client;

import com.malphasos.malphasos.client.application.model.AreaEquipment;
import com.malphasos.malphasos.client.application.model.ClientOverview;
import com.malphasos.malphasos.client.application.model.ClientOverviewQuery;
import com.malphasos.malphasos.client.application.ports.input.ClientOverviewServicePort;
import com.malphasos.malphasos.client.application.ports.output.ClientEquipmentStatsPort;
import com.malphasos.malphasos.client.application.ports.output.ClientOverviewPersistencePort;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El listado de clientes, contado en el servidor (2026-12-04).
 *
 * <p>Sedes y ciudades las cuenta la consulta de la página; los equipos los da {@code equipment} por área, y
 * aquí se suman por cliente. Son dos preguntas: las áreas de la página, para sus filas, y las de todos los
 * clientes activos, para el total del encabezado. Quien no puede leer equipos no recibe ni una ni otra.
 */
@Service
@RequiredArgsConstructor
public class ClientOverviewService implements ClientOverviewServicePort {

    private final ClientOverviewPersistencePort clientOverviewPersistencePort;
    private final ClientEquipmentStatsPort clientEquipmentStatsPort;

    @Override
    @Transactional(readOnly = true)
    public ClientOverview list(ClientOverviewQuery consulta, ReadScope alcance) {
        Set<UUID> visibles = alcance.coversEverything() ? null : alcance.visibleClients();

        // Sin clientes visibles no hay nada que contar, y preguntarlo sería un «IN ()».
        if (visibles != null && visibles.isEmpty()) {
            return ClientOverview.empty(consulta);
        }

        ClientOverview pagina = clientOverviewPersistencePort.find(consulta, visibles);
        ClientOverview.Totals totales = clientOverviewPersistencePort.totals(visibles);

        if (!consulta.conEquipos()) {
            return new ClientOverview(pagina.filas(), pagina.total(), pagina.pagina(), pagina.tamano(), totales);
        }

        Map<UUID, Suma> porCliente = sumar(clientOverviewPersistencePort.areasOf(
                pagina.filas().stream().map(ClientOverview.Row::id).toList()));
        long equiposActivos = sumar(clientOverviewPersistencePort.areasOfActiveClients(visibles)).values().stream()
                .mapToLong(Suma::equipos)
                .sum();

        return new ClientOverview(
                pagina.filas().stream()
                        .map(fila -> {
                            Suma suma = porCliente.getOrDefault(fila.id(), Suma.NADA);
                            return fila.conEquipos(suma.equipos(), suma.ultimo());
                        })
                        .toList(),
                pagina.total(),
                pagina.pagina(),
                pagina.tamano(),
                new ClientOverview.Totals(totales.clientes(), totales.sedes(), equiposActivos));
    }

    /** Los equipos de cada área, sumados por el cliente al que pertenece. */
    private Map<UUID, Suma> sumar(Map<UUID, UUID> clienteDeCadaArea) {
        Map<UUID, Suma> porCliente = new HashMap<>();

        if (clienteDeCadaArea.isEmpty()) {
            return porCliente;
        }

        for (AreaEquipment area : clientEquipmentStatsPort.equipmentByArea(clienteDeCadaArea.keySet())) {
            UUID cliente = clienteDeCadaArea.get(area.idArea());
            if (cliente != null) {
                porCliente.merge(cliente, new Suma(area.equipos(), area.ultimoServicio()), Suma::mas);
            }
        }

        return porCliente;
    }

    private record Suma(long equipos, LocalDateTime ultimo) {

        static final Suma NADA = new Suma(0, null);

        Suma mas(Suma otra) {
            LocalDateTime masReciente = ultimo == null
                    ? otra.ultimo
                    : otra.ultimo == null || ultimo.isAfter(otra.ultimo) ? ultimo : otra.ultimo;
            return new Suma(equipos + otra.equipos, masReciente);
        }
    }
}
