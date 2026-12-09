package com.malphasos.malphasos.client.application.services.client;

import com.malphasos.malphasos.client.application.model.AreaEquipment;
import com.malphasos.malphasos.client.application.model.ClientOverview;
import com.malphasos.malphasos.client.application.model.ClientOverviewQuery;
import com.malphasos.malphasos.client.application.model.ClientSituation;
import com.malphasos.malphasos.client.application.ports.input.ClientOverviewServicePort;
import com.malphasos.malphasos.client.application.ports.output.ClientEquipmentStatsPort;
import com.malphasos.malphasos.client.application.ports.output.ClientOverviewPersistencePort;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El listado de clientes, contado en el servidor (2026-12-04).
 *
 * <p>Sedes y ciudades las cuenta la consulta de la página; los equipos los da {@code equipment} por área, y
 * aquí se suman por cliente. Son dos preguntas: las áreas de los clientes que cumplen la búsqueda, para sus
 * filas y sus recuadros, y las de todos los clientes activos, para el total del encabezado. Quien no puede
 * leer equipos no recibe ni una ni otra.
 *
 * <p><b>Los recuadros, desde el 2026-12-06</b> (pedido por el usuario): cuántos clientes de los que cumplen
 * la búsqueda y los filtros tienen equipos fuera de servicio, cuántos llevan un año sin servicio y cuántos
 * no tienen equipos. La situación se deduce de los equipos, que son de otro módulo, así que no se puede
 * filtrar en SQL: se cuentan todos los que cumplen lo demás —un centenar de clientes, no miles— y la
 * página se pide acotada a los de la situación elegida.
 */
@Service
public class ClientOverviewService implements ClientOverviewServicePort {

    private final ClientOverviewPersistencePort clientOverviewPersistencePort;
    private final ClientEquipmentStatsPort clientEquipmentStatsPort;
    private final Clock reloj;

    @Autowired
    public ClientOverviewService(
            ClientOverviewPersistencePort clientOverviewPersistencePort,
            ClientEquipmentStatsPort clientEquipmentStatsPort,
            @Value("${app.time-zone:America/Bogota}") String zona) {
        this(clientOverviewPersistencePort, clientEquipmentStatsPort, Clock.system(ZoneId.of(zona)));
    }

    public ClientOverviewService(
            ClientOverviewPersistencePort clientOverviewPersistencePort,
            ClientEquipmentStatsPort clientEquipmentStatsPort,
            Clock reloj) {
        this.clientOverviewPersistencePort = clientOverviewPersistencePort;
        this.clientEquipmentStatsPort = clientEquipmentStatsPort;
        this.reloj = reloj;
    }

    @Override
    @Transactional(readOnly = true)
    public ClientOverview list(ClientOverviewQuery consulta, ReadScope alcance) {
        Set<UUID> visibles = alcance.coversEverything() ? null : alcance.visibleClients();

        // Sin clientes visibles no hay nada que contar, y preguntarlo sería un «IN ()».
        if (visibles != null && visibles.isEmpty()) {
            return ClientOverview.empty(consulta);
        }

        ClientOverview.Totals totales = clientOverviewPersistencePort.totals(visibles);

        if (!consulta.conEquipos()) {
            ClientOverview pagina = clientOverviewPersistencePort.find(consulta, visibles, null);
            return new ClientOverview(pagina.filas(), pagina.total(), pagina.pagina(), pagina.tamano(), totales);
        }

        List<UUID> coinciden = clientOverviewPersistencePort.ids(consulta, visibles);
        Map<UUID, Suma> porCliente = sumar(clientOverviewPersistencePort.areasOf(coinciden));
        LocalDateTime haceUnAnio = LocalDateTime.now(reloj).minusYears(1);
        ClientOverview.Situations situaciones = contar(coinciden, porCliente, haceUnAnio);

        Set<UUID> soloEstos = null;
        if (consulta.situacion() != null) {
            Predicate<Suma> esa = situacion(consulta.situacion(), haceUnAnio);
            soloEstos = new LinkedHashSet<>();
            for (UUID cliente : coinciden) {
                if (esa.test(porCliente.getOrDefault(cliente, Suma.NADA))) {
                    soloEstos.add(cliente);
                }
            }
        }

        ClientOverview pagina = soloEstos != null && soloEstos.isEmpty()
                ? ClientOverview.empty(consulta)
                : clientOverviewPersistencePort.find(consulta, visibles, soloEstos);
        long equiposActivos = sumar(clientOverviewPersistencePort.areasOfActiveClients(visibles)).values().stream()
                .mapToLong(Suma::equipos)
                .sum();

        return new ClientOverview(
                pagina.filas().stream()
                        .map(fila -> {
                            Suma suma = porCliente.getOrDefault(fila.id(), Suma.NADA);
                            return fila.conEquipos(suma.equipos(), suma.fuera(), suma.ultimo());
                        })
                        .toList(),
                pagina.total(),
                pagina.pagina(),
                pagina.tamano(),
                new ClientOverview.Totals(totales.clientes(), totales.sedes(), equiposActivos),
                situaciones);
    }

    private static ClientOverview.Situations contar(
            List<UUID> clientes, Map<UUID, Suma> porCliente, LocalDateTime haceUnAnio) {
        long fuera = 0;
        long sinServicio = 0;
        long sinEquipos = 0;

        for (UUID cliente : clientes) {
            Suma suma = porCliente.getOrDefault(cliente, Suma.NADA);
            fuera += situacion(ClientSituation.FUERA_DE_SERVICIO, haceUnAnio).test(suma) ? 1 : 0;
            sinServicio += situacion(ClientSituation.SIN_SERVICIO_UN_ANIO, haceUnAnio).test(suma) ? 1 : 0;
            sinEquipos += situacion(ClientSituation.SIN_EQUIPOS, haceUnAnio).test(suma) ? 1 : 0;
        }

        return new ClientOverview.Situations(clientes.size(), fuera, sinServicio, sinEquipos);
    }

    /**
     * Cuándo un cliente está en cada situación. «Sin servicio en un año» es tener equipos y que el último
     * servicio de todos ellos, si lo hubo, sea de hace más de un año: uno sin equipos no espera ninguno.
     */
    private static Predicate<Suma> situacion(ClientSituation situacion, LocalDateTime haceUnAnio) {
        return switch (situacion) {
            case FUERA_DE_SERVICIO -> suma -> suma.fuera() > 0;
            case SIN_SERVICIO_UN_ANIO -> suma -> suma.equipos() > 0
                    && (suma.ultimo() == null || suma.ultimo().isBefore(haceUnAnio));
            case SIN_EQUIPOS -> suma -> suma.equipos() == 0;
        };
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
                porCliente.merge(cliente, new Suma(area.equipos(), area.fueraDeServicio(), area.ultimoServicio()),
                        Suma::mas);
            }
        }

        return porCliente;
    }

    private record Suma(long equipos, long fuera, LocalDateTime ultimo) {

        static final Suma NADA = new Suma(0, 0, null);

        Suma mas(Suma otra) {
            LocalDateTime masReciente = ultimo == null
                    ? otra.ultimo
                    : otra.ultimo == null || ultimo.isAfter(otra.ultimo) ? ultimo : otra.ultimo;
            return new Suma(equipos + otra.equipos, fuera + otra.fuera, masReciente);
        }
    }
}
